package be.ugent.idlab.knows.mtr.report;

import be.ugent.idlab.knows.mtr.MtrException;
import be.ugent.idlab.knows.mtr.run.CaseResult;
import be.ugent.idlab.knows.mtr.run.Outcome;
import be.ugent.idlab.knows.mtr.run.Report;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

/**
 * Exports a report as the CSV of the RML implementation report: {@code testcase_id,status,notes}, with the status
 * {@code passed}, {@code failed} or {@code inapplicable}. Only the corpora whose overlay names a report module are
 * exported, and deferred cases are left out.
 */
public final class ImplementationReport {
    private static final int MAX_LISTED = 5;

    private ImplementationReport() {
    }

    /**
     * Exports a report.
     *
     * @param report the report of a complete run
     * @return the CSV
     * @throws MtrException when the run is partial, no corpus is reported, or a case was skipped for another reason
     *                      than being deferred
     */
    public static String export(Report report) {
        if (!report.caseFilter().isEmpty()) {
            throw new MtrException("cannot export a partial run (--case " + String.join(",", report.caseFilter())
                    + ")");
        }
        Set<String> reported = report.corpora().stream().filter(c -> c.reportModule() != null)
                .map(Report.CorpusInfo::name).collect(Collectors.toSet());
        if (reported.isEmpty()) {
            throw new MtrException("no corpus in this report has a report-module in its overlay");
        }
        List<CaseResult> cases = report.cases().stream().filter(c -> reported.contains(c.corpus()))
                .sorted(Comparator.comparing(CaseResult::id)).toList();
        List<String> skipped = cases.stream().filter(c -> c.outcome() == Outcome.SKIPPED && !c.deferred())
                .map(CaseResult::id).toList();
        if (!skipped.isEmpty()) {
            throw new MtrException("cannot export: " + skipped.size() + " case(s) were skipped for another reason than"
                    + " being deferred, such as "
                    + String.join(", ", skipped.subList(0, Math.min(MAX_LISTED, skipped.size()))));
        }
        StringBuilder out = new StringBuilder();
        try (CSVPrinter printer = new CSVPrinter(out, CSVFormat.DEFAULT.builder().setRecordSeparator("\n").get())) {
            printer.printRecord("testcase_id", "status", "notes");
            for (CaseResult c : cases) {
                if (c.outcome() != Outcome.SKIPPED) {
                    printer.printRecord(c.id(), status(c.outcome()), c.notes());
                }
            }
        } catch (IOException e) {
            throw new MtrException("cannot write the CSV: " + e.getMessage(), e);
        }
        return out.toString();
    }

    private static String status(Outcome outcome) {
        return switch (outcome) {
            case PASSED -> "passed";
            case INAPPLICABLE -> "inapplicable";
            default -> "failed";
        };
    }
}
