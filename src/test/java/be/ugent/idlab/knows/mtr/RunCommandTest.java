package be.ugent.idlab.knows.mtr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import be.ugent.idlab.knows.mtr.Fixture.Run;
import be.ugent.idlab.knows.mtr.run.CaseResult;
import be.ugent.idlab.knows.mtr.run.ErrorCheck;
import be.ugent.idlab.knows.mtr.run.Outcome;
import be.ugent.idlab.knows.mtr.run.Report;
import be.ugent.idlab.knows.mtr.run.ReportFiles;
import be.ugent.idlab.knows.mtr.run.Verdict;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs the whole {@code mtr run} pipeline on a tiny corpus with a fake engine. */
class RunCommandTest {
    private static final String DATA = "_:a <http://ex/p> \"1\" .\n<http://ex/s> <http://ex/p> <http://ex/o> .\n";
    private static final String SAME_DATA = "_:z <http://ex/p> \"1\" .\n<http://ex/s> <http://ex/p> <http://ex/o> .\n";
    private static final String OTHER = "<http://ex/s> <http://ex/p> <http://ex/other> .\n";

    @TempDir
    Path tmp;

    Path corpus;
    Path overlay;
    Path engine;
    List<String> engineVariables;

    @BeforeEach
    void setUp() throws IOException {
        Fixture fixture = new Fixture(tmp.resolve("corpus"));
        fixture.addCase("PASS-1", Map.of("mapping.ttl", "default data.nq", "data.nq", DATA, "output.nq", SAME_DATA),
                List.of("output.nq"), false);
        fixture.addCase("ABSENT-1", Map.of("mapping.ttl", "absent output.nq\ndefault data.nq", "data.nq", DATA,
                "output.nq", SAME_DATA), List.of("output.nq"), false);
        fixture.addCase("FAIL-1", Map.of("mapping.ttl", "default data.nq", "data.nq", DATA, "output.nq", OTHER),
                List.of("output.nq"), false);
        fixture.addCase("ERR-1", Map.of("mapping.ttl", "fail boom", "output.nq", SAME_DATA),
                List.of("output.nq"), false);
        fixture.addCase("NEG-1", Map.of("mapping.ttl", "fail boom"), List.of(), true);
        fixture.addCase("NEG-OUTPUT-1", Map.of("mapping.ttl", "fail boom", "output.nq", SAME_DATA),
                List.of("output.nq"), true);
        fixture.addCase("NOERR-1", Map.of("mapping.ttl", "default data.nq", "data.nq", DATA), List.of(), true);
        fixture.addCase("TARGET-1", Map.of("mapping.ttl", "default a.nq\ntarget dump.nq b.nq\ntarget extra/x.txt b.nq",
                "a.nq", DATA, "b.nq", OTHER, "default.nq", SAME_DATA, "dump.nq", OTHER),
                List.of("default.nq", "dump.nq"), false);
        fixture.addCase("TARGET-MISSING-1", Map.of("mapping.ttl", "default a.nq", "a.nq", DATA,
                "default.nq", SAME_DATA, "dump.nq", OTHER), List.of("default.nq", "dump.nq"), false);
        fixture.addCase("DIR-1", Map.of("mapping.ttl", "directory data.nq", "data.nq", DATA, "output.nq", SAME_DATA),
                List.of("output.nq"), false);
        String withoutNewline = "<http://ex/s> <http://ex/p> <http://ex/o> .";
        String second = "<http://ex/s> <http://ex/p> <http://ex/o2> .\n";
        fixture.addCase("DIR-2", Map.of("mapping.ttl", "directory a.nq b.nq", "a.nq", withoutNewline, "b.nq", second,
                "output.nq", withoutNewline + "\n" + second), List.of("output.nq"), false);
        fixture.addCase("MARK-1", Map.of("mapping.ttl", "directory data.nq\nmarker _SUCCESS\nmarker .part-0.crc",
                "data.nq", DATA, "output.nq", SAME_DATA), List.of("output.nq"), false);
        fixture.addCase("DUP-1", Map.of("mapping.ttl", "default data.nq", "data.nq", DATA + DATA, "output.nq", SAME_DATA),
                List.of("output.nq"), false);
        fixture.addCase("INPROG-1", Map.of("mapping.ttl", "default data.nq\ninprogress", "data.nq", DATA,
                "output.nq", SAME_DATA), List.of("output.nq"), false);
        fixture.addCase("EMPTY-1", Map.of("mapping.ttl", "default data.nq", "data.nq", "", "output.nq", ""),
                List.of("output.nq"), false);
        fixture.addCase("REQ-1", Map.of("mapping.ttl", "default data.nq", "data.nq", DATA, "output.nq", SAME_DATA),
                List.of("output.nq"), false);
        fixture.addCase("DEFER-1", Map.of("mapping.ttl", "fail never run", "output.nq", SAME_DATA),
                List.of("output.nq"), false);
        fixture.addCase("ADAPT-1", Map.of("mapping.ttl", "default data.nq", "data.nq", DATA, "output.nq", OTHER),
                List.of("output.nq"), false);
        corpus = fixture.finish();
        Fixture.write(tmp.resolve("adaptations/ADAPT-1/output.nq"), SAME_DATA);
        overlay = tmp.resolve("fixture.yaml");
        Fixture.write(overlay, """
                name: fixture
                source: {repo: "https://example.com/fixture", commit: "0123456789abcdef", path: test-cases}
                report-module: fixture-module
                cases:
                  REQ-1: {requires: [mqtt]}
                  DEFER-1: {deferred: "live endpoint"}
                  ADAPT-1:
                    adaptation: {reason: "upstream output is wrong", issue: "https://example.com/issue/1", files: adaptations/ADAPT-1}
                """);
        engine = tmp.resolve("fake.yaml");
        engineVariables = Fixture.fakeEngine(engine);
    }

    private Run run(Path report, String... extra) {
        List<String> args = new ArrayList<>(List.of("run", "--engine", engine.toString(), "--corpus", corpus.toString(),
                "--overlay", overlay.toString(), "--jobs", "4", "--timeout", "60s", "--out", report.toString(),
                "--run-dir", tmp.resolve("run").toString()));
        args.addAll(engineVariables);
        args.addAll(List.of(extra));
        return Fixture.mtr(args.toArray(String[]::new));
    }

    private static CaseResult result(Report report, String id) {
        return report.cases().stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void runsEveryKindOfCaseAndJudgesIt() throws IOException {
        Path reportFile = tmp.resolve("report.json");
        Run run = run(reportFile);
        assertEquals(1, run.status(), run.err() + run.out());
        Report report = ReportFiles.read(reportFile);

        assertEquals("fake", report.engine().name());
        assertEquals("1.2.3", report.engine().version());
        assertEquals("fixture", report.corpora().get(0).name());
        assertEquals("0123456789abcdef", report.corpora().get(0).source().commit());
        assertEquals("fixture-module", report.corpora().get(0).reportModule());
        assertEquals(18, report.cases().size());

        assertEquals(Outcome.PASSED, result(report, "PASS-1").outcome());
        assertEquals(Outcome.PASSED, result(report, "ABSENT-1").outcome(), "the expected output is not in the working copy");
        CaseResult failed = result(report, "FAIL-1");
        assertEquals(Outcome.FAILED, failed.outcome());
        assertTrue(failed.diff().contains("<http://ex/other>"), failed.diff());
        CaseResult error = result(report, "ERR-1");
        assertEquals(Outcome.ERROR, error.outcome());
        assertTrue(error.message().contains("boom"), error.message());
        assertEquals(Outcome.PASSED, result(report, "NEG-1").outcome());
        assertTrue(result(report, "NEG-1").message().contains("boom"));
        assertEquals(Outcome.PASSED, result(report, "NEG-OUTPUT-1").outcome(),
                "an error case that also names an output is judged by the error");
        assertEquals(Outcome.NO_ERROR, result(report, "NOERR-1").outcome());
        CaseResult target = result(report, "TARGET-1");
        assertEquals(Outcome.PASSED, target.outcome(), target.message() + target.diff());
        assertEquals(List.of("extra/x.txt"), target.extraFiles());
        assertEquals(Outcome.FAILED, result(report, "TARGET-MISSING-1").outcome());
        assertTrue(result(report, "TARGET-MISSING-1").diff().contains("dump.nq"));
        assertEquals(Outcome.PASSED, result(report, "DIR-1").outcome());
        CaseResult directory = result(report, "DIR-2");
        assertEquals(Outcome.PASSED, directory.outcome(), "the parts of a folder are joined line by line: " + directory.diff());
        CaseResult markers = result(report, "MARK-1");
        assertEquals(Outcome.PASSED, markers.outcome(), "marker and hidden files are not output: " + markers.message());
        CaseResult duplicates = result(report, "DUP-1");
        assertEquals(Outcome.PASSED, duplicates.outcome());
        assertEquals(2, duplicates.duplicates());
        CaseResult incomplete = result(report, "INPROG-1");
        assertEquals(Outcome.ERROR, incomplete.outcome());
        assertTrue(incomplete.message().contains("incomplete part file"), incomplete.message());
        assertEquals(Outcome.PASSED, result(report, "EMPTY-1").outcome(), "an empty expected output matches a missing one");
        assertEquals(Outcome.SKIPPED, result(report, "REQ-1").outcome());
        assertEquals("requirement unavailable: mqtt (the runner has no MQTT broker)",
                result(report, "REQ-1").message());
        CaseResult deferred = result(report, "DEFER-1");
        assertEquals(Outcome.SKIPPED, deferred.outcome());
        assertTrue(deferred.deferred());
        assertEquals("deferred: live endpoint", deferred.message());
        CaseResult adapted = result(report, "ADAPT-1");
        assertEquals(Outcome.PASSED, adapted.outcome(), adapted.message() + adapted.diff());
        assertTrue(adapted.adapted());

        assertEquals(Verdict.REGRESSION, failed.verdict());
        assertEquals(Verdict.MET, result(report, "PASS-1").verdict());
        assertTrue(run.out().contains("regressions ("), run.out());
        assertTrue(Files.isRegularFile(tmp.resolve("run/PASS-1/stdout.log")));
        assertTrue(Files.isRegularFile(tmp.resolve("run/PASS-1/out/default.nq")));
    }

    @Test
    void knownFailuresMeetTheirExpectationAndTheRunSucceeds() throws IOException {
        Path expectations = tmp.resolve("expected-results.csv");
        Fixture.write(expectations, """
                testcase_id,status,notes
                FAIL-1,failed,awaiting a fix
                ERR-1,failed,engine crash
                NOERR-1,failed,
                TARGET-MISSING-1,failed,logical targets
                INPROG-1,inapplicable,part files
                """);
        Path reportFile = tmp.resolve("report.json");
        Run run = run(reportFile, "--expectations", expectations.toString());
        assertEquals(0, run.status(), run.out() + run.err());
        Report report = ReportFiles.read(reportFile);
        assertEquals(Verdict.MET, result(report, "FAIL-1").verdict());
        assertEquals("awaiting a fix", result(report, "FAIL-1").notes());
        CaseResult inapplicable = result(report, "INPROG-1");
        assertEquals(Outcome.INAPPLICABLE, inapplicable.outcome(), "an inapplicable case is not run");
        assertFalse(Files.exists(tmp.resolve("run/INPROG-1")));
    }

    @Test
    void anUnexpectedPassFailsTheRunUnlessItIsOnlyAWarning() throws IOException {
        Path expectations = tmp.resolve("expected-results.csv");
        Fixture.write(expectations, """
                testcase_id,status,notes
                PASS-1,failed,thought to fail
                FAIL-1,failed,x
                ERR-1,failed,x
                NOERR-1,failed,x
                TARGET-MISSING-1,failed,x
                INPROG-1,failed,x
                """);
        Run strict = run(tmp.resolve("strict.json"), "--expectations", expectations.toString());
        assertEquals(1, strict.status(), strict.out());
        assertTrue(strict.out().contains("unexpected passes (1, fails the run): PASS-1"), strict.out());
        Run lenient = run(tmp.resolve("lenient.json"), "--expectations", expectations.toString(),
                "--unexpected-pass", "warn");
        assertEquals(0, lenient.status(), lenient.out());
        assertTrue(lenient.out().contains("unexpected passes (1, warning): PASS-1"), lenient.out());
        assertEquals(Verdict.UNEXPECTED_PASS, result(ReportFiles.read(tmp.resolve("lenient.json")), "PASS-1").verdict());
    }

    @Test
    void aTimeoutKillsTheEngineAndIsReported() throws IOException {
        Fixture timeoutCorpus = new Fixture(tmp.resolve("timeout-corpus"))
                .addCase("SLOW-1", Map.of("mapping.ttl", "sleep 60000", "output.nq", SAME_DATA), List.of("output.nq"),
                        false)
                .addCase("SLOW-NEG-1", Map.of("mapping.ttl", "sleep 60000"), List.of(), true);
        Path reportFile = tmp.resolve("timeout.json");
        List<String> args = new ArrayList<>(List.of("run", "--engine", engine.toString(), "--corpus",
                timeoutCorpus.finish().toString(), "--jobs", "2", "--timeout", "1s", "--out", reportFile.toString(),
                "--run-dir", tmp.resolve("run").toString()));
        args.addAll(engineVariables);
        Run run = Fixture.mtr(args.toArray(String[]::new));
        assertEquals(1, run.status(), run.err());
        Report report = ReportFiles.read(reportFile);
        assertEquals(Outcome.TIMEOUT, result(report, "SLOW-1").outcome());
        assertEquals(Outcome.TIMEOUT, result(report, "SLOW-NEG-1").outcome(), "a timeout is not an error report");
    }

    @Test
    void anErrorCaseChecksTheErrorClassOfTheEnginesReportAndKeepsItsOutcome() throws IOException {
        String prefix = "@prefix rer: <https://w3id.org/dre/rer#> .\n";
        Path kinds = new Fixture(tmp.resolve("kinds"))
                .addCase("KIND-SUB", Map.of("mapping.ttl", "report r.ttl\nfail bad IRI",
                        "r.ttl", prefix + "[] rer:hasError [ a rer:InvalidIRI ] ."), List.of(), true)
                .addCase("KIND-OTHER", Map.of("mapping.ttl", "report r.ttl\nfail no source",
                        "r.ttl", prefix + "[] rer:hasError [ a rer:SourceAccessError ] ."), List.of(), true)
                .addCase("KIND-UNREADABLE", Map.of("mapping.ttl", "report r.ttl\nfail boom", "r.ttl", "not turtle"),
                        List.of(), true)
                .addCase("KIND-NO-REPORT", Map.of("mapping.ttl", "fail boom"), List.of(), true)
                .finish();
        Path kindsOverlay = tmp.resolve("kinds.yaml");
        Fixture.write(kindsOverlay, """
                name: kinds
                cases:
                  KIND-SUB: {expected-error: "rer:InvalidOutputRDF"}
                  KIND-OTHER: {expected-error: "rer:InvalidIRI"}
                  KIND-UNREADABLE: {expected-error: "rer:InvalidIRI"}
                  KIND-NO-REPORT: {expected-error: "rer:InvalidIRI"}
                """);
        Path reportFile = tmp.resolve("kinds.json");
        List<String> args = new ArrayList<>(List.of("run", "--engine", engine.toString(), "--corpus", kinds.toString(),
                "--overlay", kindsOverlay.toString(), "--out", reportFile.toString(), "--run-dir",
                tmp.resolve("run").toString()));
        args.addAll(engineVariables);
        Run run = Fixture.mtr(args.toArray(String[]::new));
        assertEquals(0, run.status(), "a mismatched error class leaves the run green: " + run.err() + run.out());
        Report report = ReportFiles.read(reportFile);
        assertTrue(report.cases().stream().allMatch(c -> c.outcome() == Outcome.PASSED), report.toString());
        assertEquals(new ErrorCheck("rer:InvalidOutputRDF", List.of("rer:InvalidIRI"), true),
                result(report, "KIND-SUB").errorCheck());
        assertEquals(new ErrorCheck("rer:InvalidIRI", List.of("rer:SourceAccessError"), false),
                result(report, "KIND-OTHER").errorCheck());
        assertEquals(new ErrorCheck("rer:InvalidIRI", List.of(), false), result(report, "KIND-UNREADABLE").errorCheck());
        assertNull(result(report, "KIND-NO-REPORT").errorCheck(), "an engine without a report is not checked");
    }

    @Test
    void aVariantIsPassedToTheEngineAndRecorded() throws IOException {
        Path reportFile = tmp.resolve("variant.json");
        Run run = run(reportFile, "--variant", "fail-all", "--case", "PASS-1,NEG-1");
        assertEquals(1, run.status(), run.out());
        Report report = ReportFiles.read(reportFile);
        assertEquals("fail-all", report.engine().variant());
        assertEquals(List.of("PASS-1", "NEG-1"), List.of(report.cases().get(0).id(), report.cases().get(1).id()));
        assertEquals(Outcome.ERROR, result(report, "PASS-1").outcome());
        assertTrue(result(report, "PASS-1").message().contains("variant makes every case fail"));
        assertEquals(List.of("PASS-1", "NEG-1"), report.caseFilter());
    }

    @Test
    void severalCorporaRunIntoOneReport() throws IOException {
        Path other = new Fixture(tmp.resolve("other"))
                .addCase("PASS-2", Map.of("mapping.ttl", "default data.nq", "data.nq", DATA, "output.nq", SAME_DATA),
                        List.of("output.nq"), false)
                .finish();
        Path reportFile = tmp.resolve("two.json");
        List<String> args = new ArrayList<>(List.of("run", "--engine", engine.toString(), "--corpus",
                corpus + "," + other, "--case", "PASS-*", "--out", reportFile.toString(), "--run-dir",
                tmp.resolve("run").toString()));
        args.addAll(engineVariables);
        Run run = Fixture.mtr(args.toArray(String[]::new));
        assertEquals(0, run.status(), run.err() + run.out());
        Report report = ReportFiles.read(reportFile);
        assertEquals(List.of("corpus", "other"), report.corpora().stream().map(Report.CorpusInfo::name).toList());
        assertEquals(List.of("corpus/PASS-1", "other/PASS-2"),
                report.cases().stream().map(c -> c.corpus() + "/" + c.id()).toList());
    }

    @Test
    void usageAndInfrastructureErrorsExitWithTwo() throws IOException {
        assertEquals(2, run(tmp.resolve("x.json"), "--case", "NO-SUCH-*").status());
        Run overlayWithTwo = run(tmp.resolve("x.json"), "--corpus", corpus.toString());
        assertEquals(2, overlayWithTwo.status(), "an overlay belongs to a single corpus folder");
        assertTrue(overlayWithTwo.err().contains("--overlay"), overlayWithTwo.err());
        Path copy = tmp.resolve("copy");
        Fixture.write(copy.resolve("metadata.csv"), Fixture.HEADER + "\n"
                + Fixture.row("PASS-1", "mod", "mapping.ttl", List.of(), false) + "\n");
        Run sameId = Fixture.mtr("run", "--engine", engine.toString(), "--corpus", corpus + "," + copy,
                "--set", engineVariables.get(1), "--set", engineVariables.get(3));
        assertEquals(2, sameId.status(), "a case id names its run folder, so it is unique across corpora");
        assertTrue(sameId.err().contains("case PASS-1 of copy is also in another corpus"), sameId.err());
        assertEquals(2, run(tmp.resolve("x.json"), "--variant", "unknown").status());
        assertEquals(2, run(tmp.resolve("x.json"), "--expectations", tmp.resolve("missing.csv").toString()).status());
        assertEquals(2, run(tmp.resolve("x.json"), "--unexpected-pass", "maybe").status());
        assertEquals(2, Fixture.mtr("run", "--engine", engine.toString(), "--corpus", corpus.toString(), "--jobs", "0",
                "--set", engineVariables.get(1), "--set", engineVariables.get(3)).status());
        for (String timeout : List.of("0", "0s", "-5", "abc")) {
            Run run = Fixture.mtr("run", "--engine", engine.toString(), "--corpus", corpus.toString(), "--timeout",
                    timeout, "--set", engineVariables.get(1), "--set", engineVariables.get(3));
            assertEquals(2, run.status(), timeout);
        }
        Run quietTooLong = Fixture.mtr("run", "--engine", engine.toString(), "--corpus", "proposed", "--timeout", "5s",
                "--set", engineVariables.get(1), "--set", engineVariables.get(3));
        assertEquals(2, quietTooLong.status(), "the stream case of proposed cannot end within the timeout");
        assertTrue(quietTooLong.err().contains("--stream-quiet must be shorter than --timeout"), quietTooLong.err());
        assertEquals(2, Fixture.mtr("run", "--engine", engine.toString()).status());
        Run missingVariable = Fixture.mtr("run", "--engine", engine.toString(), "--corpus", corpus.toString());
        assertEquals(2, missingVariable.status());
        assertTrue(missingVariable.err().contains("needs a value"), missingVariable.err());
    }
}
