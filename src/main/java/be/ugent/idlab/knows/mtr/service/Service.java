package be.ugent.idlab.knows.mtr.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** A service that a case can require, such as a database or a message broker. */
public interface Service extends AutoCloseable {

    /** Returns why the service cannot be used in this run, or null when it can. */
    String unavailable();

    /**
     * Prepares the service for one case and reserves it until the session closes.
     *
     * @param workDir the working copy of the case, with its seed files
     * @return the session, with the values of the placeholders in the case's mapping
     * @throws ServiceException when the service cannot be prepared with the files of the case
     */
    Session open(Path workDir) throws ServiceException;

    /** Stops the service. */
    @Override
    void close();

    /** A reservation of a service for one case. */
    interface Session extends AutoCloseable {

        /** Returns the placeholders of the mapping, such as {@code CONNECTIONDSN}, and their values. */
        Map<String, String> placeholders();

        /**
         * Hands the service the messages of a stream case, before the engine starts. A service that serves no stream
         * ignores them.
         *
         * @param topic    the topic to publish on, or null
         * @param messages the messages, in the order they are sent
         * @throws ServiceException when the messages cannot be published
         */
        default void feed(String topic, List<byte[]> messages) throws ServiceException {
            // nothing to feed
        }

        /** Releases the service for the next case. */
        @Override
        default void close() {
            // nothing to release
        }
    }
}
