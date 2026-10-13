package be.ugent.idlab.knows.mtr;

/** A usage or infrastructure error: the command stops and exits with status 2. */
public class MtrException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public MtrException(String message) {
        super(message);
    }

    public MtrException(String message, Throwable cause) {
        super(message, cause);
    }
}
