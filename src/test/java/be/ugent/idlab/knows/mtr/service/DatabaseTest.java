package be.ugent.idlab.knows.mtr.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import be.ugent.idlab.knows.mtr.Fixture;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/**
 * The databases in Docker, seeded the way the upstream io-registry cases expect. These tests pull three images and
 * start three containers, so they run only with {@code -Dmtr.docker=true}.
 */
@EnabledIfSystemProperty(named = "mtr.docker", matches = "true")
class DatabaseTest {
    @TempDir
    Path tmp;

    private Path seed(String name, String sql) throws IOException {
        Path work = tmp.resolve(name);
        Fixture.write(work.resolve(Database.SEED), sql);
        return work;
    }

    /** Opens a session with a seed, reads the table through the placeholders the engine gets, and checks a reset. */
    private void check(Database database, String seed, String user, String password, String select)
            throws Exception {
        try (database) {
            try (Service.Session session = database.open(seed(database + "-1", seed))) {
                Map<String, String> placeholders = session.placeholders();
                assertEquals(placeholders.get("CONNECTIONDSN"), placeholders.get("$CONNECTIONDSN"));
                try (Connection connection = DriverManager.getConnection(placeholders.get("CONNECTIONDSN"), user,
                        password); Statement statement = connection.createStatement();
                        ResultSet rows = statement.executeQuery(select)) {
                    assertTrue(rows.next());
                    assertEquals("Venus", rows.getString(1));
                }
            }
            try (Service.Session session = database.open(seed(database + "-2", "SELECT 1;"))) {
                try (Connection connection = DriverManager.getConnection(session.placeholders().get("CONNECTIONDSN"),
                        user, password); Statement statement = connection.createStatement()) {
                    assertThrows(SQLException.class, () -> statement.executeQuery(select),
                            "every case starts from an empty database");
                }
            }
            ServiceException broken = assertThrows(ServiceException.class,
                    () -> database.open(seed(database + "-3", "CREATE TABLE broken (;")));
            assertTrue(broken.getMessage().startsWith("cannot seed"), broken.getMessage());
            database.open(seed(database + "-4", "SELECT 1;")).close();
        }
    }

    @Test
    void mysqlAsTheRegistryCasesUseIt() throws Exception {
        check(Database.mysql(() -> true), """
                USE test;
                DROP TABLE IF EXISTS test.student;
                CREATE TABLE student (
                  Name VARCHAR(50)
                );
                INSERT INTO student values ('Venus');
                """, "root", "", "SELECT Name FROM student");
    }

    @Test
    void postgresqlAsTheRegistryCasesUseIt() throws Exception {
        check(Database.postgresql(() -> true), """
                DROP TABLE IF EXISTS student CASCADE ;
                CREATE TABLE student (
                  "Name" VARCHAR(50)
                );
                INSERT INTO student values ('Venus');
                """, "postgres", "password", "SELECT \"Name\" FROM student");
    }

    @Test
    void sqlserverAsTheRegistryCasesUseIt() throws Exception {
        check(Database.sqlserver(() -> true), """
                USE TestDB;
                EXEC sp_msforeachtable 'ALTER TABLE ? NOCHECK CONSTRAINT all'
                EXEC sp_msforeachtable 'DROP TABLE ?'

                CREATE TABLE student (
                  "Name" VARCHAR(50)
                );
                INSERT INTO student values ('Venus');
                """, "sa", "YourSTRONG!Passw0rd;", "SELECT Name FROM student");
    }
}
