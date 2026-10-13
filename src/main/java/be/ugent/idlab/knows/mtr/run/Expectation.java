package be.ugent.idlab.knows.mtr.run;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * What an engine is expected to do with a case.
 *
 * @param status the expected status
 * @param notes  why, such as the step or issue that tracks it; empty when none
 */
public record Expectation(Status status, String notes) {

    /** The expectation of a case that the expectations file does not list. */
    public static final Expectation PASS = new Expectation(Status.PASSED, "");

    /** The statuses of the implementation report. */
    public enum Status {
        /** The engine passes the case. */
        PASSED("passed"),
        /** The engine is known to fail the case. */
        FAILED("failed"),
        /** The case is out of scope for the engine, and is not run. */
        INAPPLICABLE("inapplicable");

        private final String value;

        Status(String value) {
            this.value = value;
        }

        /** Returns the name used in the expectations file and in reports. */
        @JsonValue
        public String value() {
            return value;
        }
    }

    /**
     * Compares an outcome with this expectation. A skipped case is not judged.
     *
     * @param outcome what happened to the case
     * @return whether the expectation is met, or the case regressed, or it passes unexpectedly
     */
    public Verdict verdict(Outcome outcome) {
        if (outcome == Outcome.SKIPPED || outcome == Outcome.INAPPLICABLE) {
            return Verdict.MET;
        }
        return switch (status) {
            case PASSED -> outcome == Outcome.PASSED ? Verdict.MET : Verdict.REGRESSION;
            case FAILED -> outcome == Outcome.PASSED ? Verdict.UNEXPECTED_PASS : Verdict.MET;
            case INAPPLICABLE -> Verdict.MET;
        };
    }
}
