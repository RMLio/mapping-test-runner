package be.ugent.idlab.knows.mtr.service;

import be.ugent.idlab.knows.mtr.MtrException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.ext.ScriptUtils;
import org.testcontainers.mssqlserver.MSSQLServerContainer;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * A database in a Docker container, with the database, user and password that the upstream mappings name. The
 * container starts when the first case needs it and serves one case at a time: before each case the database is
 * recreated empty and seeded from the case's {@code resource.sql}.
 */
public final class Database implements Service {
    /** The seed script of a case, in its working copy. */
    public static final String SEED = "resource.sql";

    private final String name;
    private final Supplier<JdbcDatabaseContainer<?>> factory;
    private final List<String> reset;
    private final Function<JdbcDatabaseContainer<?>, String> engineUrl;
    private final BooleanSupplier docker;
    /** The reservation of the database: one permit, taken by {@link #open} and returned when the session closes. */
    private final Semaphore reservation = new Semaphore(1);
    private JdbcDatabaseContainer<?> container;

    private Database(String name, Supplier<JdbcDatabaseContainer<?>> factory, List<String> reset,
            Function<JdbcDatabaseContainer<?>, String> engineUrl, BooleanSupplier docker) {
        this.name = name;
        this.factory = factory;
        this.reset = reset;
        this.engineUrl = engineUrl;
        this.docker = docker;
    }

    /** MySQL 8.4 with database {@code test}, user {@code root} and an empty password. */
    static Database mysql(BooleanSupplier docker) {
        return new Database("mysql", () -> new MySQLContainer("mysql:8.4").withDatabaseName("test")
                .withUsername("root").withPassword(""),
                List.of("DROP DATABASE IF EXISTS test", "CREATE DATABASE test", "USE test"),
                JdbcDatabaseContainer::getJdbcUrl, docker);
    }

    /** PostgreSQL 17 with database {@code test} and user {@code postgres}, which logs in with any password. */
    static Database postgresql(BooleanSupplier docker) {
        return new Database("postgresql", () -> new PostgreSQLContainer("postgres:17").withDatabaseName("test")
                .withUsername("postgres").withPassword("postgres").withEnv("POSTGRES_HOST_AUTH_METHOD", "trust"),
                List.of("DROP SCHEMA public CASCADE", "CREATE SCHEMA public"),
                JdbcDatabaseContainer::getJdbcUrl, docker);
    }

    /** SQL Server 2022 with database {@code TestDB}, user {@code sa} and password {@code YourSTRONG!Passw0rd;}. */
    static Database sqlserver(BooleanSupplier docker) {
        return new Database("sqlserver", () -> new MSSQLServerContainer("mcr.microsoft.com/mssql/server:2022-latest")
                .acceptLicense().withPassword("YourSTRONG!Passw0rd;"),
                List.of("USE master",
                        "IF DB_ID('TestDB') IS NOT NULL ALTER DATABASE TestDB SET SINGLE_USER WITH ROLLBACK IMMEDIATE",
                        "DROP DATABASE IF EXISTS TestDB", "CREATE DATABASE TestDB", "USE TestDB"),
                c -> c.getJdbcUrl() + ";databaseName=TestDB", docker);
    }

    @Override
    public String unavailable() {
        return docker.getAsBoolean() ? null : "Docker is not available";
    }

    @Override
    public Session open(Path workDir) throws ServiceException {
        try {
            reservation.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MtrException("interrupted while waiting for " + name, e);
        }
        try {
            JdbcDatabaseContainer<?> started = start();
            Path seed = workDir.resolve(SEED);
            try (Connection connection = started.createConnection("")) {
                List<String> statements = new ArrayList<>(reset);
                if (Files.isRegularFile(seed)) {
                    ScriptUtils.splitSqlScript(SEED, Files.readString(seed, StandardCharsets.UTF_8), ";", "--", "/*",
                            "*/", statements);
                }
                try (Statement statement = connection.createStatement()) {
                    for (String sql : statements) {
                        statement.execute(sql);
                    }
                }
            } catch (SQLException | IOException | RuntimeException e) {
                throw new ServiceException("cannot seed " + name + " from " + SEED + ": " + rootMessage(e), e);
            }
            String url = engineUrl.apply(started);
            Map<String, String> placeholders = Map.of("CONNECTIONDSN", url, "$CONNECTIONDSN", url,
                    "$USERNAME", started.getUsername(), "$PASSWORD", started.getPassword());
            return new Session() {
                @Override
                public Map<String, String> placeholders() {
                    return placeholders;
                }

                @Override
                public void close() {
                    reservation.release();
                }
            };
        } catch (ServiceException | RuntimeException e) {
            reservation.release();
            throw e;
        }
    }

    private JdbcDatabaseContainer<?> start() {
        if (container == null) {
            JdbcDatabaseContainer<?> created = factory.get();
            try {
                created.start();
            } catch (RuntimeException e) {
                created.close();
                throw new MtrException("cannot start " + name + " in Docker: " + rootMessage(e), e);
            }
            container = created;
        }
        return container;
    }

    private static String rootMessage(Throwable e) {
        Throwable cause = e;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause == e ? String.valueOf(e.getMessage()) : e.getMessage() + " (" + cause.getMessage() + ")";
    }

    @Override
    public void close() {
        reservation.acquireUninterruptibly();
        try {
            if (container != null) {
                container.close();
                container = null;
            }
        } finally {
            reservation.release();
        }
    }
}
