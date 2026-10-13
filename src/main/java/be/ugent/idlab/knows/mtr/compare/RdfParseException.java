package be.ugent.idlab.knows.mtr.compare;

/** An RDF file that cannot be read: an unknown syntax, a damaged archive or a syntax error. */
public class RdfParseException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    RdfParseException(String message) {
        super(message);
    }

    RdfParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
