package be.ugent.idlab.knows.mtr.report;

import be.ugent.idlab.knows.mtr.run.CaseResult;
import be.ugent.idlab.knows.mtr.run.Outcome;
import be.ugent.idlab.knows.mtr.run.Report;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Compares the outcomes of two reports, case by case. */
public final class ReportDiff {

    /**
     * A case whose outcome differs between two reports.
     *
     * @param corpus the corpus name
     * @param id     the case id
     * @param before the outcome in the first report, or null when the case is not in it
     * @param after  the outcome in the second report, or null when the case is not in it
     */
    public record Change(String corpus, String id, Outcome before, Outcome after) {
    }

    private ReportDiff() {
    }

    /**
     * Returns the cases whose outcome differs, or that only one report has: first those of the second report in its
     * order, then those only in the first.
     *
     * @param before the first report
     * @param after  the second report
     * @return the changes
     */
    public static List<Change> changes(Report before, Report after) {
        Map<String, CaseResult> first = index(before);
        List<Change> changes = new ArrayList<>();
        for (CaseResult result : after.cases()) {
            CaseResult previous = first.remove(key(result));
            Outcome was = previous == null ? null : previous.outcome();
            if (was != result.outcome()) {
                changes.add(new Change(result.corpus(), result.id(), was, result.outcome()));
            }
        }
        first.values().forEach(r -> changes.add(new Change(r.corpus(), r.id(), r.outcome(), null)));
        return changes;
    }

    private static Map<String, CaseResult> index(Report report) {
        Map<String, CaseResult> index = new LinkedHashMap<>();
        report.cases().forEach(c -> index.put(key(c), c));
        return index;
    }

    private static String key(CaseResult result) {
        return result.corpus() + "/" + result.id();
    }

    /**
     * Renders the changes between two reports as markdown, for a merge request description.
     *
     * @param before the earlier report
     * @param after  the later report
     * @return markdown
     */
    public static String markdown(Report before, Report after) {
        StringBuilder out = new StringBuilder();
        out.append("## Coverage diff\n\n");
        out.append(label(before)).append(" -> ").append(label(after)).append("\n\n");
        out.append("Passed: ").append(before.count(Outcome.PASSED)).append(" / ").append(before.cases().size())
                .append(" -> ").append(after.count(Outcome.PASSED)).append(" / ").append(after.cases().size())
                .append("\n\n");
        List<Change> changes = changes(before, after);
        if (changes.isEmpty()) {
            return out.append("No case changed outcome.\n").toString();
        }
        out.append("| Case | Before | After |\n|---|---|---|\n");
        for (Change change : changes) {
            out.append("| ").append(MarkdownReport.cell(change.id())).append(" | ").append(name(change.before()))
                    .append(" | ").append(name(change.after())).append(" |\n");
        }
        return out.toString();
    }

    private static String name(Outcome outcome) {
        return outcome == null ? "-" : outcome.value();
    }

    static String label(Report report) {
        String variant = report.engine().variant() == null ? "" : " (variant " + report.engine().variant() + ")";
        return report.engine().name() + " " + report.engine().version() + variant;
    }
}
