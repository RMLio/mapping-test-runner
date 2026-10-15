package be.ugent.idlab.knows.mtr.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import be.ugent.idlab.knows.mtr.Fixture;
import be.ugent.idlab.knows.mtr.corpus.Case;
import be.ugent.idlab.knows.mtr.corpus.Corpus;
import be.ugent.idlab.knows.mtr.engine.CommandAdapter;
import be.ugent.idlab.knows.mtr.service.Services;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Stream cases against the WebSocket server of the runner, with the fake engine as a stream job. */
class StreamCaseTest {
    private static final String FIRST = "<http://ex/a> <http://ex/p> \"1\" .";
    private static final String SECOND = "<http://ex/b> <http://ex/p> \"2\" .";
    private static final String FOREVER = "sleep 600000\n";

    @TempDir
    Path tmp;

    Services services;
    CommandAdapter adapter;

    @BeforeEach
    void setUp() throws IOException {
        List<String> variables = Fixture.fakeEngine(tmp.resolve("fake.yaml"));
        adapter = CommandAdapter.load(tmp.resolve("fake.yaml"), Map.of(
                "java", variables.get(1).substring("java=".length()),
                "classpath", variables.get(3).substring("classpath=".length())));
        services = Services.standard(true);
    }

    @AfterEach
    void tearDown() {
        services.close();
    }

    /** Runs one stream case whose engine script is given; the feed is the two messages FIRST and SECOND. */
    private CaseResult run(String script, Duration timeout) throws IOException {
        Fixture fixture = new Fixture(tmp.resolve("corpus"));
        fixture.addCase("WS-1", Map.of("mapping.ttl", script, "m1.nq", FIRST, "m2.nq", SECOND, "both.nq",
                FIRST + "\n" + SECOND, "output.nq", FIRST + "\n" + SECOND + "\n"), List.of("output.nq"), false);
        fixture.finish();
        Path overlay = tmp.resolve("overlay.yaml");
        Fixture.write(overlay, "name: fixture\ncases:\n  WS-1: {requires: [websocket], stream: {messages: [m1.nq, m2.nq]}}\n");
        Case c = Corpus.load(tmp.resolve("corpus"), overlay).cases().get(0);
        CaseRunner runner = new CaseRunner(adapter, tmp.resolve("run"), timeout, Duration.ofSeconds(1), null,
                Expectations.none(), services);
        return runner.run("fixture", c);
    }

    @Test
    void theEngineGetsTheFeedAndIsStoppedOnceItsOutputIsQuiet() throws IOException {
        CaseResult result = run("pid pid.txt\nlisten ws://localhost/data 2\n" + FOREVER, Duration.ofSeconds(60));
        assertEquals(Outcome.PASSED, result.outcome(), result.message() + result.diff());
        assertTrue(result.durationMs() < 30_000, "the run stops once the output is quiet, long before the timeout");
        long pid = Long.parseLong(Files.readString(tmp.resolve("run/WS-1/work/pid.txt")));
        assertFalse(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false), "the engine was stopped");
        assertTrue(Files.readString(tmp.resolve("run/WS-1/work/mapping.ttl")).contains("ws://127.0.0.1:"),
                "the mapping names the port of the server");
    }

    @Test
    void quietOutputThatDiffersFails() throws IOException {
        CaseResult result = run("default m2.nq\n" + FOREVER, Duration.ofSeconds(60));
        assertEquals(Outcome.FAILED, result.outcome());
        assertTrue(result.diff().contains("<http://ex/a>"), result.diff());
    }

    @Test
    void outputThatKeepsChangingRunsUntilTheTimeout() throws IOException {
        CaseResult result = run("default m1.nq\nsleep 500\ndefault both.nq\nsleep 500\n".repeat(10) + FOREVER,
                Duration.ofSeconds(3));
        assertEquals(Outcome.TIMEOUT, result.outcome());
        assertEquals("the output did not stay unchanged for 1000 ms within 3 s", result.message());
    }

    @Test
    void anEngineWithoutOutputRunsUntilTheTimeout() throws IOException {
        CaseResult result = run(FOREVER, Duration.ofSeconds(2));
        assertEquals(Outcome.TIMEOUT, result.outcome());
        assertEquals("no output after 2 s", result.message());
    }

    @Test
    void anEngineThatEndsByItselfIsJudgedByItsExitStatus() throws IOException {
        CaseResult result = run("fail cannot reach the source\n", Duration.ofSeconds(60));
        assertEquals(Outcome.ERROR, result.outcome());
        assertTrue(result.message().contains("cannot reach the source"), result.message());
    }
}
