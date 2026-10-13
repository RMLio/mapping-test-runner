package be.ugent.idlab.knows.mtr.run;

import be.ugent.idlab.knows.mtr.MtrException;
import be.ugent.idlab.knows.mtr.corpus.Case;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

/** Runs the cases of a corpus, several at a time. */
public final class Runner {
    private final CaseRunner caseRunner;
    private final int jobs;

    /**
     * Creates a runner.
     *
     * @param caseRunner runs one case
     * @param jobs       the number of cases to run at the same time
     */
    public Runner(CaseRunner caseRunner, int jobs) {
        this.caseRunner = caseRunner;
        this.jobs = jobs;
    }

    /**
     * Runs cases and returns their results in the order of the cases.
     *
     * @param corpus   the name of the corpus
     * @param cases    the cases to run
     * @param progress called with each result as soon as it is ready, possibly from several threads
     * @return the results
     * @throws MtrException when a case cannot be run at all; the other cases are abandoned
     */
    public List<CaseResult> run(String corpus, List<Case> cases, Consumer<CaseResult> progress) {
        ExecutorService executor = Executors.newFixedThreadPool(Math.max(1, Math.min(jobs, cases.size())));
        try {
            List<Future<CaseResult>> futures = new ArrayList<>();
            for (Case c : cases) {
                futures.add(executor.submit(() -> {
                    CaseResult result = caseRunner.run(corpus, c);
                    progress.accept(result);
                    return result;
                }));
            }
            List<CaseResult> results = new ArrayList<>();
            for (Future<CaseResult> future : futures) {
                results.add(future.get());
            }
            return results;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof MtrException mtr) {
                throw mtr;
            }
            throw new MtrException("a case failed unexpectedly: " + e.getCause(), e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MtrException("interrupted", e);
        } finally {
            executor.shutdownNow();
        }
    }
}
