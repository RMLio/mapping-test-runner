package be.ugent.idlab.knows.mtr.engine;

/** An engine run on a stream case: the engine runs until it ends by itself or the runner stops it. */
public interface StreamRun {

    /** Returns how the run ended when the engine ended by itself, or null while it runs. */
    RunResult ended();

    /** Stops the engine and everything it started. Stopping an engine that has ended does nothing. */
    void stop();
}
