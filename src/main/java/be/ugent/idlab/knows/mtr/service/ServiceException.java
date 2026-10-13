package be.ugent.idlab.knows.mtr.service;

/** A service cannot be prepared with the files of one case, such as a seed script that fails. */
public class ServiceException extends Exception {
    private static final long serialVersionUID = 1L;

    public ServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
