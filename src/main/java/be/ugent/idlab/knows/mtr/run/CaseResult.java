package be.ugent.idlab.knows.mtr.run;

import be.ugent.idlab.knows.mtr.corpus.Case;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * The result of one case in a run, as written to {@code report.json}.
 *
 * @param corpus      the corpus name
 * @param id          the case id
 * @param module      the specification module of the case
 * @param outcome     what happened
 * @param expected    the status the expectations file gives the case
 * @param notes       the notes of that expectation
 * @param verdict     how the outcome compares with the expectation
 * @param adapted     whether an adaptation changes the case
 * @param deferred    whether the overlay defers the case
 * @param durationMs  the time the engine took, in milliseconds
 * @param message     the failure message or the reason for a skip
 * @param duplicates  the number of repeated statements in the default output and the targets
 * @param diff        the difference between the expected and the actual output
 * @param extraFiles  the files the engine wrote beyond the expected ones
 * @param errorCheck  whether the engine reported the expected error class, or null when it was not checked
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record CaseResult(String corpus, String id, String module, Outcome outcome, Expectation.Status expected,
        String notes, Verdict verdict, boolean adapted, boolean deferred, long durationMs, String message,
        long duplicates, String diff, List<String> extraFiles, ErrorCheck errorCheck) {

    /** Reads the fields that a report omits when empty as empty. */
    public CaseResult {
        notes = notes == null ? "" : notes;
        message = message == null ? "" : message;
        diff = diff == null ? "" : diff;
        extraFiles = extraFiles == null ? List.of() : List.copyOf(extraFiles);
    }

    /**
     * Creates a result and derives its verdict from the expectation.
     *
     * @param corpus      the corpus name
     * @param c           the case
     * @param expectation the case's expectation
     * @param outcome     what happened
     * @return the result, with no timing, message or diff
     */
    public static CaseResult of(String corpus, Case c, Expectation expectation,
            Outcome outcome) {
        return new CaseResult(corpus, c.id(), c.specification(), outcome, expectation.status(), expectation.notes(),
                expectation.verdict(outcome), c.adapted(), c.deferred() != null, 0, "", 0, "", List.of(), null);
    }

    /** Returns a copy with the engine's run time, failure message, duplicates, diff and extra files. */
    public CaseResult withDetails(long newDurationMs, String newMessage, long newDuplicates, String newDiff,
            List<String> newExtraFiles) {
        return new CaseResult(corpus, id, module, outcome, expected, notes, verdict, adapted, deferred,
                newDurationMs, newMessage, newDuplicates, newDiff, newExtraFiles, errorCheck);
    }

    /** Returns a copy with an error check. */
    public CaseResult withErrorCheck(ErrorCheck newErrorCheck) {
        return new CaseResult(corpus, id, module, outcome, expected, notes, verdict, adapted, deferred, durationMs,
                message, duplicates, diff, extraFiles, newErrorCheck);
    }

    /** Returns a copy with a message. */
    public CaseResult withMessage(String newMessage) {
        return withDetails(durationMs, newMessage, duplicates, diff, extraFiles);
    }
}
