package be.ugent.idlab.knows.mtr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import be.ugent.idlab.knows.mtr.Fixture.Run;
import be.ugent.idlab.knows.mtr.corpus.Source;
import be.ugent.idlab.knows.mtr.run.CaseResult;
import be.ugent.idlab.knows.mtr.run.Expectation;
import be.ugent.idlab.knows.mtr.run.Outcome;
import be.ugent.idlab.knows.mtr.run.Report;
import be.ugent.idlab.knows.mtr.run.ReportFiles;
import be.ugent.idlab.knows.mtr.run.Verdict;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CommandLineTest {
    @TempDir
    Path tmp;

    private Path file(String name, String content) throws IOException {
        Path file = tmp.resolve(name);
        Fixture.write(file, content);
        return file;
    }

    private static CaseResult result(String id, Outcome outcome) {
        Verdict verdict = outcome == Outcome.PASSED ? Verdict.MET : Verdict.REGRESSION;
        return new CaseResult("rml-core", id, "core", outcome, Expectation.Status.PASSED, "", verdict, false, false, 5,
                "", 0, "", List.of(), null);
    }

    private Path report(String name, CaseResult... cases) {
        Path file = tmp.resolve(name);
        ReportFiles.write(new Report("0.1.0", new Report.EngineInfo("weaver", "0.4.0", null),
                List.of(new Report.CorpusInfo("rml-core", new Source("https://example.com/r", "abc", "t"), "core")),
                List.of(), List.of(cases)), file);
        return file;
    }

    @Test
    void compareOutputExitsZeroWhenTheFilesAreIsomorphic() throws IOException {
        Path expected = file("expected.nq", "_:a <http://p> \"1\" <http://g> .\n");
        Path actual = file("actual.nq", "_:z <http://p> \"1\" <http://g> .\n");
        Run run = Fixture.mtr("compare-output", expected.toString(), actual.toString());
        assertEquals(0, run.status(), run.err());
        assertEquals("equal", run.out().strip());
    }

    @Test
    void compareOutputExitsOneWithTheDiffOnStdout() throws IOException {
        Path expected = file("expected.nq", "<http://a> <http://p> \"1\" .\n");
        Path actual = file("actual.nq", "<http://a> <http://p> \"2\" .\n");
        Run run = Fixture.mtr("compare-output", expected.toString(), actual.toString());
        assertEquals(1, run.status());
        assertTrue(run.out().startsWith("different\n"), run.out());
        assertTrue(run.out().contains("missing quads (expected, not in the output): 1\n  <http://a> <http://p> \"1\" ."),
                run.out());
        assertTrue(run.out().contains("extra quads (in the output, not expected): 1\n  <http://a> <http://p> \"2\" ."),
                run.out());
    }

    @Test
    void compareOutputExitsTwoOnAUsageOrParseError() throws IOException {
        Path good = file("good.nq", "<http://a> <http://p> \"1\" .\n");
        Path broken = file("broken.nq", "this is not RDF\n");
        Run parseError = Fixture.mtr("compare-output", good.toString(), broken.toString());
        assertEquals(2, parseError.status());
        assertTrue(parseError.err().contains("broken.nq"), parseError.err());
        assertEquals(2, Fixture.mtr("compare-output", good.toString(), tmp.resolve("missing.nq").toString()).status());
        assertEquals(2, Fixture.mtr("compare-output", good.toString()).status());
        assertEquals(2, Fixture.mtr("compare-output", good.toString(), file("x.unknown", "x").toString()).status());
    }

    @Test
    void compareOutputReadsCompressedFilesAndOtherSyntaxes() throws IOException {
        Path nquads = file("a.nq", "<http://example.com/s> <http://example.com/p> \"o\" <http://example.com/g> .\n");
        Path trig = file("b.trig", "<http://example.com/g> { <http://example.com/s> <http://example.com/p> \"o\" }\n");
        assertEquals(0, Fixture.mtr("compare-output", nquads.toString(), trig.toString()).status());
    }

    @Test
    void reportRendersMarkdownAndJUnit() {
        Path report = report("report.json", result("A", Outcome.PASSED), result("B", Outcome.FAILED));
        Run markdown = Fixture.mtr("report", report.toString(), "--md");
        assertEquals(0, markdown.status(), markdown.err());
        assertTrue(markdown.out().contains("| rml-core | 1 | 2 |"), markdown.out());
        Run junit = Fixture.mtr("report", report.toString(), "--junit");
        assertEquals(0, junit.status(), junit.err());
        assertTrue(junit.out().startsWith("<?xml"), junit.out());
        assertEquals(2, Fixture.mtr("report", report.toString()).status(), "a format is required");
        assertEquals(2, Fixture.mtr("report", report.toString(), "--md", "--junit").status());
        assertEquals(2, Fixture.mtr("report", tmp.resolve("missing.json").toString(), "--md").status());
    }

    @Test
    void diffRendersTheChangedCases() {
        Path before = report("before.json", result("A", Outcome.FAILED), result("B", Outcome.PASSED));
        Path after = report("after.json", result("A", Outcome.PASSED), result("B", Outcome.PASSED));
        Run run = Fixture.mtr("diff", before.toString(), after.toString(), "--md");
        assertEquals(0, run.status(), run.err());
        assertTrue(run.out().contains("| A | failed | passed |"), run.out());
    }

    @Test
    void compareExitsZeroForIdenticalOutcomesAndOneOtherwise() {
        Path a = report("a.json", result("A", Outcome.PASSED), result("B", Outcome.FAILED));
        Path same = report("same.json", result("A", Outcome.PASSED), result("B", Outcome.FAILED));
        Path other = report("other.json", result("A", Outcome.PASSED), result("B", Outcome.ERROR));
        Run identical = Fixture.mtr("compare", a.toString(), same.toString());
        assertEquals(0, identical.status());
        assertTrue(identical.out().contains("identical outcomes on 2 cases"), identical.out());
        Run different = Fixture.mtr("compare", a.toString(), other.toString());
        assertEquals(1, different.status());
        assertTrue(different.out().contains("B: failed -> error"), different.out());
    }

    @Test
    void exportWritesTheCsvAndRefusesPartialRuns() {
        Path complete = report("complete.json", result("A", Outcome.PASSED), result("B", Outcome.FAILED));
        Run run = Fixture.mtr("export", complete.toString());
        assertEquals(0, run.status(), run.err());
        assertEquals("testcase_id,status,notes\nA,passed,\nB,failed,\n", run.out());

        Path partial = tmp.resolve("partial.json");
        ReportFiles.write(new Report("0.1.0", new Report.EngineInfo("weaver", "0.4.0", null),
                List.of(new Report.CorpusInfo("rml-core", null, "core")), List.of("A*"),
                List.of(result("A", Outcome.PASSED))), partial);
        assertEquals(2, Fixture.mtr("export", partial.toString()).status());
    }

    @Test
    void fetchKeepsACachedCorpusAndRejectsAnUnknownOne() throws IOException {
        Path cache = tmp.resolve("cache");
        Files.createDirectories(cache.resolve("rml-core@de2b55d842acef4f5c0546ec74cd36a46e2acb79"));
        Run cached = Fixture.mtr("fetch", "--cache", cache.toString(), "rml-core");
        assertEquals(0, cached.status(), cached.err());
        assertTrue(cached.out().startsWith("rml-core de2b55d842acef4f5c0546ec74cd36a46e2acb79 cached: "), cached.out());
        Run unknown = Fixture.mtr("fetch", "--cache", cache.toString(), "rml-core", "rml-nothing");
        assertEquals(2, unknown.status());
        assertTrue(unknown.err().contains("unknown corpus 'rml-nothing'"), unknown.err());
        assertEquals("", unknown.out(), "the names are checked before anything is fetched");
    }

    @Test
    void printsVersionAndUsage() {
        Run version = Fixture.mtr("--version");
        assertEquals(0, version.status());
        assertTrue(version.out().startsWith("mtr "), version.out());
        Run usage = Fixture.mtr();
        assertEquals(0, usage.status());
        assertTrue(usage.out().contains("compare-output"), usage.out());
        assertEquals(2, Fixture.mtr("no-such-command").status());
    }
}
