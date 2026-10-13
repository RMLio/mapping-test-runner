package be.ugent.idlab.knows.mtr.engine;

/**
 * How an engine run ended.
 *
 * @param kind    whether the engine completed, failed or ran out of time
 * @param message the failure message, such as the tail of the engine's error output; empty when completed
 */
public record RunResult(Kind kind, String message) {

    /** The way a run ended. */
    public enum Kind {
        /** The engine finished and reported success. */
        COMPLETED,
        /** The engine reported a failure, or crashed. */
        FAILED,
        /** The engine was stopped at the timeout. */
        TIMEOUT
    }

    /** Returns a result for a run that finished successfully. */
    public static RunResult completed() {
        return new RunResult(Kind.COMPLETED, "");
    }

    /** Returns a result for a run that failed. */
    public static RunResult failed(String message) {
        return new RunResult(Kind.FAILED, message);
    }

    /** Returns a result for a run that was stopped at the timeout. */
    public static RunResult timeout(String message) {
        return new RunResult(Kind.TIMEOUT, message);
    }
}
