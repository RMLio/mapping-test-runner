package be.ugent.idlab.knows.mtr.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import be.ugent.idlab.knows.mtr.MtrException;
import be.ugent.idlab.knows.mtr.corpus.Source;
import be.ugent.idlab.knows.mtr.run.CaseResult;
import be.ugent.idlab.knows.mtr.run.ErrorCheck;
import be.ugent.idlab.knows.mtr.run.Expectation;
import be.ugent.idlab.knows.mtr.run.Outcome;
import be.ugent.idlab.knows.mtr.run.Report;
import be.ugent.idlab.knows.mtr.run.Verdict;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

class ReportRenderingTest {

    static CaseResult result(String id, String corpus, Outcome outcome, Expectation.Status expected, String notes,
            Verdict verdict, String message) {
        return new CaseResult(corpus, id, "", outcome, expected, notes, verdict, false, false, 1500, message, 0,
                "", List.of(), null);
    }

    static CaseResult passed(String id) {
        return result(id, "rml-core", Outcome.PASSED, Expectation.Status.PASSED, "", Verdict.MET, "");
    }

    static CaseResult regression(String id, Outcome outcome, String message) {
        return result(id, "rml-core", outcome, Expectation.Status.PASSED, "", Verdict.REGRESSION, message);
    }

    static Report report(String variant, List<CaseResult> cases) {
        return new Report("0.1.0", new Report.EngineInfo("weaver", "0.4.0", variant),
                List.of(new Report.CorpusInfo("rml-core", new Source("https://github.com/kg-construct/rml-core",
                        "82ab28d46803ba66a83c133f1db371a60116f84d", "test-cases"), "core")), List.of(), cases);
    }

    static Report sample() {
        CaseResult adapted = new CaseResult("rml-core", "ADAPTED-1", "core", Outcome.PASSED, Expectation.Status.PASSED,
                "", Verdict.MET, true, false, 10, "", 0, "", List.of(), null);
        CaseResult deferred = new CaseResult("rml-core", "DEFERRED-1", "io", Outcome.SKIPPED, Expectation.Status.PASSED,
                "", Verdict.MET, false, true, 0, "deferred: live endpoint", 0, "", List.of(), null);
        return report(null, List.of(
                passed("PASS-1"), passed("PASS-2"), adapted,
                regression("FAIL-1", Outcome.FAILED, "output differs"),
                result("FAIL-KNOWN", "rml-core", Outcome.FAILED, Expectation.Status.FAILED, "awaiting rml-core#72",
                        Verdict.MET, ""),
                regression("ERR-1", Outcome.ERROR, "exit status 1:\nboom <&> \"quoted\" \u0001"),
                result("UNEXPECTED-1", "rml-core", Outcome.PASSED, Expectation.Status.FAILED, "thought to fail",
                        Verdict.UNEXPECTED_PASS, ""),
                deferred,
                result("SKIP-1", "rml-core", Outcome.SKIPPED, Expectation.Status.PASSED, "", Verdict.MET,
                        "requirement unavailable: mysql"),
                result("OUT-1", "rml-core", Outcome.INAPPLICABLE, Expectation.Status.INAPPLICABLE, "MQTT deferred",
                        Verdict.MET, "inapplicable")));
    }

    @Test
    void markdownListsPassedOutOfTotalPerCorpusThenTheCasesThatDidNotPass() {
        String markdown = MarkdownReport.render(sample());
        assertTrue(markdown.startsWith("# weaver 0.4.0\n"), markdown);
        assertTrue(markdown.contains("rml-core (https://github.com/kg-construct/rml-core @ 82ab28d)"), markdown);
        assertTrue(markdown.contains("| rml-core | 4 | 10 |\n| **All** | 4 | 10 |\n"), markdown);
        assertTrue(markdown.contains("## rml-core\n\n| Case | Outcome | Notes |\n|---|---|---|\n"
                + "| FAIL-1 | failed | regression |\n"
                + "| FAIL-KNOWN | failed | awaiting rml-core#72 |\n"
                + "| ERR-1 | error | regression |\n"), markdown);
        assertTrue(markdown.contains("| DEFERRED-1 | skipped | deferred: live endpoint |\n"), markdown);
        assertTrue(markdown.contains("| OUT-1 | inapplicable | MQTT deferred |\n"), markdown);
        assertTrue(markdown.contains("Unexpected passes: UNEXPECTED-1\n"), markdown);
        assertTrue(markdown.contains("Adapted cases: ADAPTED-1\n"), markdown);
        assertFalse(markdown.contains("PASS-1 |"), "passing cases are not listed");
    }

    @Test
    void markdownGroupsTheCasesByCorpus() {
        String markdown = MarkdownReport.render(report(null, List.of(passed("A"),
                result("B", "rml-io", Outcome.FAILED, Expectation.Status.PASSED, "", Verdict.REGRESSION, ""))));
        assertTrue(markdown.contains("| rml-core | 1 | 1 |\n| rml-io | 0 | 1 |\n| **All** | 1 | 2 |\n"), markdown);
        assertTrue(markdown.contains("## rml-io\n"), markdown);
    }

    @Test
    void markdownCountsTheCheckedErrorClassesAndListsTheMismatches() {
        CaseResult matched = passed("NEG-1").withErrorCheck(new ErrorCheck("rer:InvalidOutputRDF",
                List.of("rer:InvalidIRI"), true));
        CaseResult mismatched = passed("NEG-2").withErrorCheck(new ErrorCheck("rer:InvalidIRI",
                List.of("rer:SourceAccessError", "rer:TemplateSyntaxError"), false));
        CaseResult unreadable = passed("NEG-3").withErrorCheck(new ErrorCheck("rer:InvalidIRI", List.of(), false));
        String markdown = MarkdownReport.render(report(null, List.of(passed("A"), matched, mismatched, unreadable)));
        assertTrue(markdown.contains("## Error classes\n\n1 of 3 checked error cases reported the expected RER error class.\n"
                + "\n| Corpus | Case | Expected | Reported |\n|---|---|---|---|\n"
                + "| rml-core | NEG-2 | rer:InvalidIRI | rer:SourceAccessError, rer:TemplateSyntaxError |\n"
                + "| rml-core | NEG-3 | rer:InvalidIRI | none |\n"), markdown);
        assertFalse(MarkdownReport.render(sample()).contains("Error classes"), "no section without a checked case");
    }

    @Test
    void markdownNamesTheVariantAndEscapesTableCells() {
        Report report = report("optimizer-off", List.of(result("A|B", "rml-core", Outcome.FAILED, Expectation.Status.FAILED,
                "line one\nline two | pipe", Verdict.MET, "")));
        String markdown = MarkdownReport.render(report);
        assertTrue(markdown.startsWith("# weaver 0.4.0 (variant optimizer-off)\n"), markdown);
        assertTrue(markdown.contains("| A\\|B | failed | line one line two \\| pipe |"), markdown);
    }

    private static Document parse(String xml) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static Element testcase(Document document, String name) {
        NodeList cases = document.getElementsByTagName("testcase");
        for (int i = 0; i < cases.getLength(); i++) {
            if (((Element) cases.item(i)).getAttribute("name").equals(name)) {
                return (Element) cases.item(i);
            }
        }
        throw new AssertionError("no testcase " + name);
    }

    private static String childTag(Element testcase) {
        return testcase.getFirstChild() == null ? "" : ((Element) testcase.getElementsByTagName("*").item(0)).getTagName();
    }

    @Test
    void junitReportsAnExpectedFailureAsSkippedAndARegressionAsAFailure() throws Exception {
        Document document = parse(JUnitReport.render(sample()));
        Element suite = (Element) document.getElementsByTagName("testsuite").item(0);
        assertEquals("rml-core", suite.getAttribute("name"));
        assertEquals("10", suite.getAttribute("tests"));
        assertEquals("2", suite.getAttribute("failures"), "a regression and an unexpected pass");
        assertEquals("1", suite.getAttribute("errors"));
        assertEquals("4", suite.getAttribute("skipped"), "an expected failure, two skips and an inapplicable case");

        assertEquals("", childTag(testcase(document, "PASS-1")));
        assertEquals("failure", childTag(testcase(document, "FAIL-1")));
        Element known = (Element) testcase(document, "FAIL-KNOWN").getElementsByTagName("skipped").item(0);
        assertEquals("expected failure (failed): awaiting rml-core#72", known.getAttribute("message"));
        assertEquals("error", childTag(testcase(document, "ERR-1")));
        assertEquals("failure", childTag(testcase(document, "UNEXPECTED-1")));
        assertEquals("skipped", childTag(testcase(document, "SKIP-1")));
        assertEquals("skipped", childTag(testcase(document, "OUT-1")));
        assertEquals("1.500", testcase(document, "PASS-1").getAttribute("time"));
        String error = testcase(document, "ERR-1").getElementsByTagName("error").item(0).getTextContent();
        assertTrue(error.contains("boom <&> \"quoted\""), error);
    }

    @Test
    void diffListsTheCasesWhoseOutcomeChanged() {
        Report before = report(null, List.of(passed("A"), regression("B", Outcome.FAILED, ""), passed("C"),
                passed("GONE")));
        Report after = report(null, List.of(passed("A"), passed("B"), regression("C", Outcome.TIMEOUT, ""),
                passed("NEW")));
        String markdown = ReportDiff.markdown(before, after);
        assertTrue(markdown.contains("Passed: 3 / 4 -> 3 / 4"), markdown);
        assertTrue(markdown.contains("| Case | Before | After |\n|---|---|---|\n| B | failed | passed |\n"
                + "| C | passed | timeout |\n| NEW | - | passed |\n| GONE | passed | - |\n"), markdown);
        assertFalse(markdown.contains("| A |"));
        assertTrue(ReportDiff.markdown(before, before).contains("No case changed outcome."));
    }

    @Test
    void exportWritesTheImplementationReportCsv() {
        Report report = new Report("0.1.0", new Report.EngineInfo("weaver", "0.4.0", null), sample().corpora(),
                List.of(), List.of(
                        passed("B-PASS"),
                        result("A-FAIL", "rml-core", Outcome.FAILED, Expectation.Status.FAILED, "awaiting, rml-core#72",
                                Verdict.MET, ""),
                        regression("C-ERR", Outcome.ERROR, "x"),
                        regression("D-NOERR", Outcome.NO_ERROR, "x"),
                        regression("E-TIME", Outcome.TIMEOUT, "x"),
                        result("F-OUT", "rml-core", Outcome.INAPPLICABLE, Expectation.Status.INAPPLICABLE, "out of scope",
                                Verdict.MET, ""),
                        new CaseResult("rml-core", "G-DEFERRED", "core", Outcome.SKIPPED, Expectation.Status.PASSED, "",
                                Verdict.MET, false, true, 0, "deferred: x", 0, "", List.of(), null)));
        assertEquals("""
                testcase_id,status,notes
                A-FAIL,failed,"awaiting, rml-core#72"
                B-PASS,passed,
                C-ERR,failed,
                D-NOERR,failed,
                E-TIME,failed,
                F-OUT,inapplicable,out of scope
                """, ImplementationReport.export(report));
    }

    @Test
    void exportRefusesWhatCannotBeReported() {
        assertThrows(MtrException.class, () -> ImplementationReport.export(sample()),
                "a skip other than a deferred case");
        Report partial = new Report("0.1.0", sample().engine(), sample().corpora(), List.of("RMLTC00*"),
                List.of(passed("A")));
        MtrException partialError = assertThrows(MtrException.class, () -> ImplementationReport.export(partial));
        assertTrue(partialError.getMessage().contains("partial run"), partialError.getMessage());
        Report unreported = new Report("0.1.0", sample().engine(),
                List.of(new Report.CorpusInfo("rml-core", null, null)), List.of(), List.of(passed("A")));
        assertThrows(MtrException.class, () -> ImplementationReport.export(unreported));
    }

    @Test
    void exportLeavesOutCorporaWithoutAReportModule() {
        Report report = new Report("0.1.0", sample().engine(), List.of(
                new Report.CorpusInfo("rml-core", null, "core"), new Report.CorpusInfo("rml-star", null, null)),
                List.of(), List.of(passed("A"), new CaseResult("rml-star", "STAR", "star", Outcome.SKIPPED,
                        Expectation.Status.PASSED, "", Verdict.MET, false, false, 0, "requirement unavailable: x", 0,
                        "", List.of(), null)));
        assertEquals("testcase_id,status,notes\nA,passed,\n", ImplementationReport.export(report));
    }
}
