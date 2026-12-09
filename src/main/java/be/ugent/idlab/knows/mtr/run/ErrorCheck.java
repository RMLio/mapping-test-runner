package be.ugent.idlab.knows.mtr.run;

import be.ugent.idlab.knows.mtr.Rer;
import be.ugent.idlab.knows.mtr.compare.RdfParseException;
import java.nio.file.Path;
import java.util.List;

/**
 * Whether an engine that failed on an error case reported the error class the case expects, in its RER report.
 * The check is informative: it leaves the outcome as it is.
 *
 * @param expected the expected class, as {@code rer:Name}
 * @param reported the classes of the errors in the report, as {@code rer:Name}; empty for an unreadable report
 * @param matched  whether a reported class is the expected class or one of its subclasses
 */
public record ErrorCheck(String expected, List<String> reported, boolean matched) {

    /** Keeps an immutable copy of the list. */
    public ErrorCheck {
        reported = reported == null ? List.of() : List.copyOf(reported);
    }

    /**
     * Checks a report.
     *
     * @param expectedError the IRI of the expected class
     * @param report        the engine's RER report
     * @return the check
     */
    static ErrorCheck of(String expectedError, Path report) {
        List<String> classes;
        try {
            classes = Rer.reportedErrors(report);
        } catch (RdfParseException e) {
            classes = List.of();
        }
        boolean matched = classes.stream().anyMatch(c -> Rer.isA(c, expectedError));
        return new ErrorCheck(Rer.curie(expectedError), classes.stream().map(Rer::curie).toList(), matched);
    }
}
