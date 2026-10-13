package be.ugent.idlab.knows.mtr.run;

import be.ugent.idlab.knows.mtr.corpus.Source;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * The result of a run: what ran, and the result of each case.
 *
 * @param runner     the version of the runner
 * @param engine     the engine that ran
 * @param corpora    the corpora that were run
 * @param caseFilter the {@code --case} patterns of a partial run; empty for a complete run
 * @param cases      the results, in corpus order
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record Report(String runner, EngineInfo engine, List<CorpusInfo> corpora, List<String> caseFilter,
        List<CaseResult> cases) {

    /** Reads the fields that a report omits when empty as empty. */
    public Report {
        corpora = corpora == null ? List.of() : List.copyOf(corpora);
        caseFilter = caseFilter == null ? List.of() : List.copyOf(caseFilter);
        cases = cases == null ? List.of() : List.copyOf(cases);
    }

    /**
     * The engine of a run.
     *
     * @param name    the engine name
     * @param version the engine version
     * @param variant the selected variant, or null
     */
    public record EngineInfo(String name, String version, String variant) {
    }

    /**
     * A corpus of a run.
     *
     * @param name         the corpus name
     * @param source       where it comes from, with its pinned commit, or null
     * @param reportModule the name in the implementation report's module list, or null
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CorpusInfo(String name, Source source, String reportModule) {
    }

    /** Returns the number of cases with an outcome. */
    public long count(Outcome outcome) {
        return cases.stream().filter(c -> c.outcome() == outcome).count();
    }

    /** Returns the cases with a verdict. */
    public List<CaseResult> withVerdict(Verdict verdict) {
        return cases.stream().filter(c -> c.verdict() == verdict).toList();
    }
}
