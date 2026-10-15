package be.ugent.idlab.knows.mtr.service;

import be.ugent.idlab.knows.mtr.corpus.StreamFeed;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import org.testcontainers.DockerClientFactory;

/** The services of a run, by the names that cases require. Stopping them stops every container that was started. */
public final class Services implements AutoCloseable {
    private final Map<String, Service> services;

    /**
     * Creates the services of a run.
     *
     * @param services the services by name
     */
    public Services(Map<String, Service> services) {
        this.services = new LinkedHashMap<>(services);
    }

    /**
     * Returns the services of a run: the databases and the Kafka broker in Docker, the WebSocket server, and the
     * internet unless the run is offline. MQTT is out of scope, so its cases are skipped.
     *
     * @param offline whether the cases that need the internet are skipped
     * @return the services
     */
    public static Services standard(boolean offline) {
        BooleanSupplier docker = new DockerCheck();
        Map<String, Service> services = new LinkedHashMap<>();
        services.put("mysql", Database.mysql(docker));
        services.put("postgresql", Database.postgresql(docker));
        services.put("sqlserver", Database.sqlserver(docker));
        services.put("internet", new Fixed(offline ? "--offline" : null));
        services.put("kafka", new Kafka(docker));
        services.put("websocket", new WebSocket());
        services.put("mqtt", new Fixed("the runner has no MQTT broker"));
        return new Services(services);
    }

    /**
     * Returns why a case cannot run with these services, or null when it can.
     *
     * @param requires the services the case requires
     * @return the unavailable services with their reasons, such as {@code mysql (Docker is not available)}
     */
    public String unavailable(List<String> requires) {
        List<String> reasons = new ArrayList<>();
        for (String name : requires) {
            Service service = services.get(name);
            String reason = service == null ? "unknown service" : service.unavailable();
            if (reason != null) {
                reasons.add(name + " (" + reason + ")");
            }
        }
        return reasons.isEmpty() ? null : String.join(", ", reasons);
    }

    /**
     * Prepares the services of one case. The services are reserved in name order, so two cases never wait for each
     * other.
     *
     * @param requires the services the case requires; each must be available
     * @param workDir  the working copy of the case
     * @return the sessions, which close together
     * @throws ServiceException when a service cannot be prepared with the files of the case
     */
    public Lease open(List<String> requires, Path workDir) throws ServiceException {
        Lease lease = new Lease();
        try {
            for (String name : new TreeSet<>(requires)) {
                lease.sessions.add(services.get(name).open(workDir));
            }
        } catch (ServiceException | RuntimeException e) {
            lease.close();
            throw e;
        }
        return lease;
    }

    @Override
    public void close() {
        services.values().forEach(Service::close);
    }

    /** The sessions of one case. */
    public static final class Lease implements AutoCloseable {
        private final List<Service.Session> sessions = new ArrayList<>();

        /** Returns the placeholders of all sessions and their values. */
        public Map<String, String> placeholders() {
            Map<String, String> placeholders = new HashMap<>();
            sessions.forEach(s -> placeholders.putAll(s.placeholders()));
            return placeholders;
        }

        /**
         * Hands the messages of a stream case to the services, before the engine starts.
         *
         * @param feed    the feed of the case
         * @param workDir the working copy of the case, which holds the message files
         * @throws ServiceException when a message file cannot be read or a service cannot publish the messages
         */
        public void feed(StreamFeed feed, Path workDir) throws ServiceException {
            List<byte[]> messages = new ArrayList<>();
            for (String file : feed.messages()) {
                try {
                    messages.add(Files.readAllBytes(workDir.resolve(file)));
                } catch (IOException e) {
                    throw new ServiceException("cannot read the stream message " + file + ": " + e.getMessage(), e);
                }
            }
            for (Service.Session session : sessions) {
                session.feed(feed.topic(), messages);
            }
        }

        @Override
        public void close() {
            for (int i = sessions.size() - 1; i >= 0; i--) {
                sessions.get(i).close();
            }
            sessions.clear();
        }
    }

    /** A service that needs no preparation: always available, or never, with a reason. */
    static final class Fixed implements Service {
        private final String reason;

        Fixed(String reason) {
            this.reason = reason;
        }

        @Override
        public String unavailable() {
            return reason;
        }

        @Override
        public Session open(Path workDir) {
            return Map::of;
        }

        @Override
        public void close() {
            // nothing runs
        }
    }

    /** Asks Testcontainers once whether Docker can be reached, when the first case needs it. */
    private static final class DockerCheck implements BooleanSupplier {
        private Boolean available;

        @Override
        public synchronized boolean getAsBoolean() {
            if (available == null) {
                available = DockerClientFactory.instance().isDockerAvailable();
            }
            return available;
        }
    }
}
