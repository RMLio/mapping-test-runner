package be.ugent.idlab.knows.mtr.engine;

/** A mapping engine that the runner can call on one case. */
public interface EngineAdapter {

    /** Returns the engine name, as it appears in reports. */
    String name();

    /** Returns the engine version, as it appears in reports. */
    String version();

    /**
     * Runs the engine on a static case and waits for it to finish or for the timeout.
     *
     * @param request what to run
     * @return how the run ended; an engine failure is a result, not an exception
     */
    RunResult run(RunRequest request);
}
