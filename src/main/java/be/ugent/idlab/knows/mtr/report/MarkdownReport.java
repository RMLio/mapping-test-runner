package be.ugent.idlab.knows.mtr.report;

import be.ugent.idlab.knows.mtr.run.CaseResult;
import be.ugent.idlab.knows.mtr.run.Outcome;
import be.ugent.idlab.knows.mtr.run.Report;
import be.ugent.idlab.knows.mtr.run.Verdict;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Renders a report as markdown: passed out of total per module, then the cases that did not pass. */
public final class MarkdownReport {
    private static final int SHORT_COMMIT = 7;

    private MarkdownReport() {
    }

    /**
     * Renders a report.
     *
     * @param report the report
     * @return markdown
     */
    public static String render(Report report) {
        StringBuilder out = new StringBuilder();
        out.append("# ").append(ReportDiff.label(report)).append("\n\n");
        out.append("Run with mapping-test-runner ").append(report.runner()).append(" on ");
        List<String> corpora = new ArrayList<>();
        report.corpora().forEach(c -> corpora.add(c.name()
                + (c.source() == null ? "" : " (" + c.source().repo() + " @ " + shortCommit(c.source().commit()) + ")")));
        out.append(corpora.isEmpty() ? "no corpus" : String.join(", ", corpora)).append(".\n\n");

        Map<String, List<CaseResult>> modules = new LinkedHashMap<>();
        for (CaseResult c : report.cases()) {
            modules.computeIfAbsent(module(c), k -> new ArrayList<>()).add(c);
        }
        out.append("| Module | Passed | Total |\n|---|---:|---:|\n");
        modules.forEach((module, cases) -> out.append("| ").append(cell(module)).append(" | ").append(passed(cases))
                .append(" | ").append(cases.size()).append(" |\n"));
        out.append("| **All** | ").append(report.count(Outcome.PASSED)).append(" | ").append(report.cases().size())
                .append(" |\n");

        modules.forEach((module, cases) -> {
            List<CaseResult> notPassed = cases.stream().filter(c -> c.outcome() != Outcome.PASSED).toList();
            if (!notPassed.isEmpty()) {
                out.append("\n## ").append(module).append("\n\n| Case | Outcome | Notes |\n|---|---|---|\n");
                notPassed.forEach(c -> out.append("| ").append(cell(c.id())).append(" | ").append(c.outcome().value())
                        .append(" | ").append(cell(notes(c))).append(" |\n"));
            }
        });
        List<String> unexpected = report.withVerdict(Verdict.UNEXPECTED_PASS).stream().map(CaseResult::id).toList();
        if (!unexpected.isEmpty()) {
            out.append("\nUnexpected passes: ").append(String.join(", ", unexpected)).append("\n");
        }
        List<String> adapted = report.cases().stream().filter(CaseResult::adapted).map(CaseResult::id).toList();
        if (!adapted.isEmpty()) {
            out.append("\nAdapted cases: ").append(String.join(", ", adapted)).append("\n");
        }
        return out.toString();
    }

    private static String module(CaseResult c) {
        return c.module().isBlank() ? c.corpus() : c.module();
    }

    private static long passed(List<CaseResult> cases) {
        return cases.stream().filter(c -> c.outcome() == Outcome.PASSED).count();
    }

    private static String notes(CaseResult c) {
        List<String> parts = new ArrayList<>();
        if (!c.notes().isBlank()) {
            parts.add(c.notes());
        }
        if (c.outcome() == Outcome.SKIPPED && !c.message().isBlank()) {
            parts.add(c.message());
        }
        if (c.adapted()) {
            parts.add("adapted");
        }
        if (c.verdict() == Verdict.REGRESSION) {
            parts.add("regression");
        }
        return String.join("; ", parts);
    }

    private static String shortCommit(String commit) {
        return commit.length() > SHORT_COMMIT ? commit.substring(0, SHORT_COMMIT) : commit;
    }

    /** Makes text safe for a table cell. */
    static String cell(String text) {
        return text.replace("|", "\\|").replaceAll("\\s*\\R\\s*", " ").strip();
    }
}
