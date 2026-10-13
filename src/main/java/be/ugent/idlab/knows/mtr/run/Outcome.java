package be.ugent.idlab.knows.mtr.run;

import com.fasterxml.jackson.annotation.JsonValue;

/** What happened to a case in a run. */
public enum Outcome {
    /** The output matches, or an error case where the engine failed. */
    PASSED("passed"),
    /** The output differs from the expected output. */
    FAILED("failed"),
    /** The engine failed or crashed on a case that expects no error, or left incomplete output. */
    ERROR("error"),
    /** An error case where the engine completed. */
    NO_ERROR("no-error"),
    /** The engine did not finish in time. */
    TIMEOUT("timeout"),
    /** The case was not run: a requirement is unavailable or the overlay defers it. */
    SKIPPED("skipped"),
    /** The case is out of scope for the engine, as its expectations declare. */
    INAPPLICABLE("inapplicable");

    private final String value;

    Outcome(String value) {
        this.value = value;
    }

    /** Returns the name used in reports and renderings. */
    @JsonValue
    public String value() {
        return value;
    }
}
