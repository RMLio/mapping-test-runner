package be.ugent.idlab.knows.mtr.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import be.ugent.idlab.knows.mtr.Fixture;
import be.ugent.idlab.knows.mtr.MtrException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CommandAdapterTest {
    @TempDir
    Path tmp;

    private Path engineFile(String yaml) throws IOException {
        Path file = tmp.resolve("engine.yaml");
        Fixture.write(file, yaml);
        return file;
    }

    private RunRequest request(String variant, Duration timeout) {
        return new RunRequest(tmp.resolve("work"), tmp.resolve("work/mapping.ttl"), "http://example.com/",
                tmp.resolve("out/default.nq"), "nquads", timeout, variant, tmp.resolve("logs"),
                tmp.resolve("logs/report.ttl"));
    }

    @Test
    void fillsInThePlaceholdersAndTheVariant() throws IOException {
        CommandAdapter adapter = CommandAdapter.load(engineFile("""
                name: demo
                version: "2.0"
                vars: {jar: demo.jar, memory: 1g}
                command: [java, "-Xmx{memory}", -jar, "{jar}", -m, "{mapping_file}", -b, "{base_iri}", -s, "{serialization}",
                          -o, "{output_file}", -r, "{report_file}", "{variant}", --done]
                variants:
                  fast: [--optimizer, R5=off]
                  slow: []
                """), Map.of("jar", "other.jar"));
        assertEquals("demo", adapter.name());
        assertEquals("2.0", adapter.version());
        List<String> plain = adapter.commandLine(request(null, Duration.ofSeconds(1)));
        assertEquals(List.of("java", "-Xmx1g", "-jar", "other.jar", "-m", tmp.resolve("work/mapping.ttl").toString(),
                "-b", "http://example.com/", "-s", "nquads", "-o", tmp.resolve("out/default.nq").toString(),
                "-r", tmp.resolve("logs/report.ttl").toString(), "--done"), plain);
        List<String> fast = adapter.commandLine(request("fast", Duration.ofSeconds(1)));
        assertEquals(List.of("--optimizer", "R5=off", "--done"), fast.subList(fast.size() - 3, fast.size()));
        assertEquals(plain, adapter.commandLine(request("slow", Duration.ofSeconds(1))));
        assertThrows(MtrException.class, () -> adapter.commandLine(request("unknown", Duration.ofSeconds(1))));
    }

    @Test
    void aValueWithBracesOrSpacesStaysOneArgument() throws IOException {
        CommandAdapter adapter = CommandAdapter.load(engineFile("""
                name: demo
                version: "2.0"
                vars: {opts: "a b $1 {x}"}
                command: [engine, "{opts}"]
                """), Map.of());
        assertEquals(List.of("engine", "a b $1 {x}"), adapter.commandLine(request(null, Duration.ofSeconds(1))));
    }

    @Test
    void readsTheVersionFromACommand() throws IOException {
        List<String> variables = Fixture.fakeEngineVariables();
        CommandAdapter adapter = CommandAdapter.load(engineFile("""
                name: demo
                version: {command: ["{java}", --version]}
                vars: {java: null, classpath: null}
                command: [engine]
                """), Map.of("java", variables.get(1).substring("java=".length()), "classpath", "x"));
        assertFalse(adapter.version().isBlank());
        assertFalse(adapter.version().contains("\n"));
    }

    @Test
    void aFailingVersionCommandIsAnError() throws IOException {
        Path file = engineFile("""
                name: demo
                version: {command: ["{java}", -cp, "{classpath}", be.ugent.idlab.knows.mtr.FakeEngine]}
                vars: {java: null, classpath: null}
                command: [engine]
                """);
        List<String> variables = Fixture.fakeEngineVariables();
        assertThrows(MtrException.class, () -> CommandAdapter.load(file, Map.of(
                "java", variables.get(1).substring("java=".length()),
                "classpath", variables.get(3).substring("classpath=".length()))));
    }

    @Test
    void rejectsInvalidEngineFiles() throws IOException {
        for (String yaml : List.of(
                "version: 1\ncommand: [e]\n",
                "name: n\ncommand: [e]\n",
                "name: n\nversion: 1\n",
                "name: n\nversion: 1\ncommand: e {x}\n",
                "name: n\nversion: 1\ncommand: [e, \"{nope}\"]\n",
                "name: n\nversion: 1\ncommand: [e, \"a{variant}\"]\n",
                "name: n\nversion: 1\ncommand: [e]\nvariants: {v: [--x]}\n",
                "name: n\nversion: 1\ncommand: [e, \"{variant}\"]\nvariants: {v: [\"{variant}\"]}\n",
                "name: n\nversion: 1\nvars: {mapping_file: x}\ncommand: [e]\n",
                "name: n\nversion: 1\nvars: {jar: null}\ncommand: [e, \"{jar}\"]\n",
                "name: n\nversion: 1\ncommand: [e]\nshell: true\n",
                "name: n\nversion: 1\ncommand: [e]\ncommand: [f]\n",
                "name: n\nversion: \"{mapping_file}\"\ncommand: [e]\n",
                "- not a mapping\n")) {
            Path file = engineFile(yaml);
            assertThrows(MtrException.class, () -> CommandAdapter.load(file, Map.of()), yaml);
        }
        Path file = engineFile("name: n\nversion: 1\nvars: {jar: a}\ncommand: [e, \"{jar}\"]\n");
        assertThrows(MtrException.class, () -> CommandAdapter.load(file, Map.of("jarr", "b")));
    }

    @Test
    void aSetValueThatIsARelativePathBecomesAbsolute() throws IOException {
        Path file = engineFile("name: n\nversion: \"{jar}|{memory}\"\nvars: {jar: null, memory: null}\ncommand: [e]\n");
        CommandAdapter adapter = CommandAdapter.load(file, Map.of("jar", "pom.xml", "memory", "1g"));
        assertEquals(Path.of("pom.xml").toAbsolutePath() + "|1g", adapter.version(),
                "the engine runs in the case's working copy, where pom.xml is no file");
        assertEquals("|1g", CommandAdapter.load(file, Map.of("jar", "", "memory", "1g")).version(),
                "an empty value is no path to the current directory");
    }

    @Test
    void aLiteralVersionTakesTheNamedValues() throws IOException {
        Path file = engineFile("name: n\nversion: \"{release}\"\nvars: {release: \"8.1.0\"}\ncommand: [e]\n");
        assertEquals("8.1.0", CommandAdapter.load(file, Map.of()).version());
        assertEquals("8.0.0", CommandAdapter.load(file, Map.of("release", "8.0.0")).version());
    }

    private CommandAdapter fake() throws IOException {
        List<String> variables = Fixture.fakeEngine(tmp.resolve("fake.yaml"));
        return CommandAdapter.load(tmp.resolve("fake.yaml"), Map.of(
                "java", variables.get(1).substring("java=".length()),
                "classpath", variables.get(3).substring("classpath=".length())));
    }

    private RunRequest fakeRequest(String script, String variant, Duration timeout) throws IOException {
        Path work = Files.createDirectories(tmp.resolve("work"));
        Fixture.write(work.resolve("mapping.ttl"), script);
        Fixture.write(work.resolve("data.nq"), "<http://a> <http://p> <http://o> .\n");
        return new RunRequest(work, work.resolve("mapping.ttl"), "http://example.com/", tmp.resolve("out/default.nq"),
                "nquads", timeout, variant, tmp.resolve("logs"), tmp.resolve("logs/report.ttl"));
    }

    @Test
    void exitStatusZeroIsCompleted() throws IOException {
        RunResult result = fake().run(fakeRequest("default data.nq", null, Duration.ofSeconds(60)));
        assertEquals(RunResult.Kind.COMPLETED, result.kind());
        assertTrue(Files.isRegularFile(tmp.resolve("out/default.nq")));
        assertTrue(Files.isRegularFile(tmp.resolve("logs/stdout.log")));
    }

    @Test
    void aNonZeroExitStatusIsAFailureWithTheTailOfStderr() throws IOException {
        RunResult result = fake().run(fakeRequest("fail mapping is invalid", null, Duration.ofSeconds(60)));
        assertEquals(RunResult.Kind.FAILED, result.kind());
        assertEquals("exit status 1:\nmapping is invalid", result.message());
    }

    @Test
    void aVariantReachesTheEngine() throws IOException {
        RunResult result = fake().run(fakeRequest("default data.nq", "fail-all", Duration.ofSeconds(60)));
        assertEquals(RunResult.Kind.FAILED, result.kind());
        assertTrue(result.message().startsWith("exit status 3"), result.message());
    }

    @Test
    void aRunThatTakesTooLongIsKilledAsATimeout() throws IOException {
        long start = System.nanoTime();
        RunResult result = fake().run(fakeRequest("sleep 60000", null, Duration.ofSeconds(1)));
        assertEquals(RunResult.Kind.TIMEOUT, result.kind());
        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 30);
    }

    @Test
    void anInterruptedRunKillsTheEngine() throws Exception {
        CommandAdapter adapter = fake();
        RunRequest request = fakeRequest("pid pid.txt\nsleep 60000", null, Duration.ofSeconds(60));
        Throwable[] thrown = new Throwable[1];
        Thread runner = new Thread(() -> {
            try {
                adapter.run(request);
            } catch (MtrException e) {
                thrown[0] = e;
            }
        });
        runner.start();
        Path pidFile = tmp.resolve("work/pid.txt");
        for (int i = 0; i < 300 && !(Files.exists(pidFile) && Files.size(pidFile) > 0); i++) {
            Thread.sleep(100);
        }
        long pid = Long.parseLong(Files.readString(pidFile));
        runner.interrupt();
        runner.join(30_000);
        assertTrue(thrown[0] instanceof MtrException, "the run stops with an infrastructure error");
        for (int i = 0; i < 100 && ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false); i++) {
            Thread.sleep(100);
        }
        assertFalse(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false), "the engine process is gone");
    }

    @Test
    void theVersionIsTheFirstNonBlankLineOfStdout() throws IOException {
        Path script = tmp.resolve("version.script");
        Fixture.write(script, "warn noise on stderr\nprint\nprint 1.9.2\nprint second line");
        List<String> variables = Fixture.fakeEngineVariables();
        CommandAdapter adapter = CommandAdapter.load(engineFile("""
                name: demo
                version: {command: ["{java}", -cp, "{classpath}", be.ugent.idlab.knows.mtr.FakeEngine, -m, "{script}"]}
                vars: {java: null, classpath: null, script: null}
                command: [engine]
                """), Map.of("java", variables.get(1).substring("java=".length()),
                "classpath", variables.get(3).substring("classpath=".length()), "script", script.toString()));
        assertEquals("1.9.2", adapter.version());
    }

    @Test
    void aVersionCommandWithoutStdoutIsAnInfrastructureError() throws IOException {
        Path script = tmp.resolve("version.script");
        Fixture.write(script, "warn only stderr");
        List<String> variables = Fixture.fakeEngineVariables();
        Path file = engineFile("""
                name: demo
                version: {command: ["{java}", -cp, "{classpath}", be.ugent.idlab.knows.mtr.FakeEngine, -m, "{script}"]}
                vars: {java: null, classpath: null, script: null}
                command: [engine]
                """);
        MtrException e = assertThrows(MtrException.class, () -> CommandAdapter.load(file, Map.of(
                "java", variables.get(1).substring("java=".length()),
                "classpath", variables.get(3).substring("classpath=".length()), "script", script.toString())));
        assertTrue(e.getMessage().contains("no output on stdout"), e.getMessage());
    }

    @Test
    void aCommandThatCannotStartIsAnInfrastructureError() throws IOException {
        CommandAdapter adapter = CommandAdapter.load(engineFile("name: n\nversion: 1\ncommand: [no-such-program-mtr]\n"),
                Map.of());
        assertThrows(MtrException.class, () -> adapter.run(fakeRequest("", null, Duration.ofSeconds(5))));
    }
}
