package be.ugent.idlab.knows.mtr.report;

import be.ugent.idlab.knows.mtr.run.CaseResult;
import be.ugent.idlab.knows.mtr.run.Outcome;
import be.ugent.idlab.knows.mtr.run.Report;
import be.ugent.idlab.knows.mtr.run.Verdict;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Renders a report as JUnit XML, for GitLab's test report. A case that fails as expected is reported as skipped,
 * with its note, so that the counts match the engine's real state; a regression and an unexpected pass are failures.
 */
public final class JUnitReport {
    private static final int MAX_TEXT = 4000;

    private enum Kind { PASS, FAILURE, ERROR, SKIPPED }

    private JUnitReport() {
    }

    /**
     * Renders a report.
     *
     * @param report the report
     * @return the XML document
     */
    public static String render(Report report) {
        Map<String, List<CaseResult>> suites = new LinkedHashMap<>();
        report.cases().forEach(c -> suites.computeIfAbsent(c.corpus(), k -> new ArrayList<>()).add(c));
        StringBuilder out = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        out.append("<testsuites name=\"").append(escape(ReportDiff.label(report))).append("\">\n");
        suites.forEach((corpus, cases) -> suite(out, corpus, cases));
        return out.append("</testsuites>\n").toString();
    }

    private static void suite(StringBuilder out, String corpus, List<CaseResult> cases) {
        long failures = cases.stream().filter(c -> kind(c) == Kind.FAILURE).count();
        long errors = cases.stream().filter(c -> kind(c) == Kind.ERROR).count();
        long skipped = cases.stream().filter(c -> kind(c) == Kind.SKIPPED).count();
        double time = cases.stream().mapToLong(CaseResult::durationMs).sum() / 1000.0;
        out.append(String.format(Locale.ROOT, "  <testsuite name=\"%s\" tests=\"%d\" failures=\"%d\" errors=\"%d\""
                + " skipped=\"%d\" time=\"%.3f\">", escape(corpus), cases.size(), failures, errors, skipped, time))
                .append('\n');
        for (CaseResult c : cases) {
            out.append(String.format(Locale.ROOT, "    <testcase classname=\"%s\" name=\"%s\" time=\"%.3f\"",
                    escape(corpus), escape(c.id()), c.durationMs() / 1000.0));
            Kind kind = kind(c);
            if (kind == Kind.PASS) {
                out.append("/>\n");
                continue;
            }
            out.append(">\n");
            String element = switch (kind) {
                case SKIPPED -> "skipped";
                case ERROR -> "error";
                default -> "failure";
            };
            out.append("      <").append(element).append(" message=\"").append(escape(message(c))).append('"');
            String detail = kind == Kind.SKIPPED ? "" : detail(c);
            if (detail.isEmpty()) {
                out.append("/>\n");
            } else {
                out.append('>').append(escape(detail)).append("</").append(element).append(">\n");
            }
            out.append("    </testcase>\n");
        }
        out.append("  </testsuite>\n");
    }

    private static Kind kind(CaseResult c) {
        if (c.outcome() == Outcome.SKIPPED || c.outcome() == Outcome.INAPPLICABLE) {
            return Kind.SKIPPED;
        }
        if (c.verdict() == Verdict.UNEXPECTED_PASS) {
            return Kind.FAILURE;
        }
        if (c.outcome() == Outcome.PASSED) {
            return Kind.PASS;
        }
        if (c.verdict() == Verdict.MET) {
            return Kind.SKIPPED;
        }
        return c.outcome() == Outcome.ERROR ? Kind.ERROR : Kind.FAILURE;
    }

    private static String message(CaseResult c) {
        String notes = c.notes().isBlank() ? "" : ": " + c.notes();
        return switch (c.outcome()) {
            case SKIPPED -> c.message();
            case INAPPLICABLE -> "inapplicable" + notes;
            case PASSED -> "unexpected pass, expected to fail" + notes;
            default -> c.verdict() == Verdict.MET
                    ? "expected failure (" + c.outcome().value() + ")" + notes
                    : c.outcome().value() + (c.message().isBlank() ? "" : ": " + firstLine(c.message()));
        };
    }

    private static String detail(CaseResult c) {
        String text = (c.message() + "\n" + c.diff()).strip();
        return text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) + "\n... (truncated)" : text;
    }

    private static String firstLine(String text) {
        return text.lines().findFirst().orElse("");
    }

    /** Escapes text for XML and drops the characters XML cannot hold. */
    private static String escape(String text) {
        StringBuilder out = new StringBuilder();
        text.codePoints().forEach(cp -> {
            if (cp == '&') {
                out.append("&amp;");
            } else if (cp == '<') {
                out.append("&lt;");
            } else if (cp == '>') {
                out.append("&gt;");
            } else if (cp == '"') {
                out.append("&quot;");
            } else if (cp == '\n' || cp == '\t' || cp == '\r' || cp >= 0x20 && cp <= 0xD7FF
                    || cp >= 0xE000 && cp <= 0xFFFD || cp >= 0x10000 && cp <= 0x10FFFF) {
                out.appendCodePoint(cp);
            }
        });
        return out.toString();
    }
}
