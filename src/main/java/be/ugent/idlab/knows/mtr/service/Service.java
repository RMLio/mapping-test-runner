package be.ugent.idlab.knows.mtr.service;

import java.nio.file.Path;
import java.util.Map;

/** A service that a case can require, such as a database. */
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

        /** Releases the service for the next case. */
        @Override
        void close();
    }
}
