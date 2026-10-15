package be.ugent.idlab.knows.mtr.service;

import be.ugent.idlab.knows.mtr.MtrException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import org.testcontainers.containers.GenericContainer;

/**
 * A service that serves one case at a time: its resource (a container, a server) starts when the first case needs it,
 * a case holds the reservation while its session is open, and the resource stops at the end of the run.
 *
 * @param <R> the resource
 */
abstract class ReservedService<R> implements Service {
    /** The service name, for messages. */
    final String name;
    /** One permit, taken by {@link #open} and returned when the session closes. */
    private final Semaphore reservation = new Semaphore(1);
    private R resource;

    /**
     * Creates the service.
     *
     * @param name the service name, for messages
     */
    ReservedService(String name) {
        this.name = name;
    }

    /** Starts the resource. */
    abstract R start();

    /**
     * Prepares the resource for one case.
     *
     * @param started the started resource
     * @param workDir the working copy of the case
     * @return the session of the case; closing it is followed by the release of the reservation
     * @throws ServiceException when the resource cannot be prepared with the files of the case
     */
    abstract Session prepare(R started, Path workDir) throws ServiceException;

    /** Stops the resource. */
    abstract void stop(R started);

    /**
     * Starts a container, or fails with the reason.
     *
     * @param created the container
     * @return the started container
     * @throws MtrException when the container cannot start
     */
    <C extends GenericContainer<?>> C startInDocker(C created) {
        try {
            created.start();
            return created;
        } catch (RuntimeException e) {
            created.close();
            throw new MtrException("cannot start " + name + " in Docker: " + rootMessage(e), e);
        }
    }

    /** Returns the message of an exception, with the message of its root cause when that is another exception. */
    static String rootMessage(Throwable e) {
        Throwable cause = e;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause == e ? String.valueOf(e.getMessage()) : e.getMessage() + " (" + cause.getMessage() + ")";
    }

    @Override
    public final Session open(Path workDir) throws ServiceException {
        try {
            reservation.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MtrException("interrupted while waiting for " + name, e);
        }
        try {
            if (resource == null) {
                resource = start();
            }
            Session session = prepare(resource, workDir);
            return new Session() {
                @Override
                public Map<String, String> placeholders() {
                    return session.placeholders();
                }

                @Override
                public void feed(String topic, List<byte[]> messages) throws ServiceException {
                    session.feed(topic, messages);
                }

                @Override
                public void close() {
                    try {
                        session.close();
                    } finally {
                        reservation.release();
                    }
                }
            };
        } catch (ServiceException | RuntimeException e) {
            reservation.release();
            throw e;
        }
    }

    @Override
    public final void close() {
        reservation.acquireUninterruptibly();
        try {
            if (resource != null) {
                stop(resource);
                resource = null;
            }
        } finally {
            reservation.release();
        }
    }
}
