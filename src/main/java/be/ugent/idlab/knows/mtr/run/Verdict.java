package be.ugent.idlab.knows.mtr.run;

import com.fasterxml.jackson.annotation.JsonValue;

/** How an outcome compares with the case's expectation. */
public enum Verdict {
    /** The outcome is the expected one. */
    MET("met"),
    /** The case does worse than expected. */
    REGRESSION("regression"),
    /** The case is expected to fail and passes. */
    UNEXPECTED_PASS("unexpected-pass");

    private final String value;

    Verdict(String value) {
        this.value = value;
    }

    /** Returns the name used in reports and renderings. */
    @JsonValue
    public String value() {
        return value;
    }
}
