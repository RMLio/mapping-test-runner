package be.ugent.idlab.knows.mtr.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import be.ugent.idlab.knows.mtr.Fixture;
import be.ugent.idlab.knows.mtr.corpus.Corpus;
import be.ugent.idlab.knows.mtr.engine.CommandAdapter;
import be.ugent.idlab.knows.mtr.service.Service;
import be.ugent.idlab.knows.mtr.service.ServiceException;
import be.ugent.idlab.knows.mtr.service.Services;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** How a case runner uses the services a case requires, with a stand-in database. */
class CaseRunnerServicesTest {
    private static final String DATA = "<http://ex/s> <http://ex/p> <http://ex/o> .\n";

    @TempDir
    Path tmp;

    final List<String> events = new ArrayList<>();
    FakeDatabase database;
    Corpus corpus;
    CaseRunner runner;

    /** Records what it is asked; a seed file containing "broken" fails. */
    final class FakeDatabase implements Service {
        String unavailable;

        @Override
        public String unavailable() {
            return unavailable;
        }

        @Override
        public Session open(Path workDir) throws ServiceException {
            try {
                String seed = Files.readString(workDir.resolve("resource.sql"));
                if (seed.contains("broken")) {
                    throw new ServiceException("cannot seed fakedb from resource.sql: syntax error", null);
                }
                events.add("seed " + seed.strip());
            } catch (IOException e) {
                throw new ServiceException("no seed", e);
            }
            return new Session() {
                @Override
                public Map<String, String> placeholders() {
                    return Map.of("CONNECTIONDSN", "jdbc:fake://db/test", "$CONNECTIONDSN", "jdbc:fake://db/test",
                            "$USERNAME", "root", "$PASSWORD", "");
                }

                @Override
                public void close() {
                    events.add("release");
                }
            };
        }

        @Override
        public void close() {
            events.add("stop");
        }
    }

    @BeforeEach
    void setUp() throws IOException {
        Fixture fixture = new Fixture(tmp.resolve("corpus"));
        fixture.addCase("DB-1", Map.of("mapping.ttl", "default data.nq\n# dsn CONNECTIONDSN\n"
                        + "# vars $CONNECTIONDSN $USERNAME [$PASSWORD]", "data.nq", DATA, "output.nq", DATA,
                "resource.sql", "CREATE TABLE t (x INT);"), List.of("output.nq"), false);
        fixture.addCase("DB-BROKEN-1", Map.of("mapping.ttl", "default data.nq", "data.nq", DATA, "output.nq", DATA,
                "resource.sql", "broken"), List.of("output.nq"), false);
        fixture.finish();
        Path overlay = tmp.resolve("overlay.yaml");
        Fixture.write(overlay, "name: fixture\ncases:\n  DB-1: {requires: [mysql]}\n  DB-BROKEN-1: {requires: [mysql]}\n");
        corpus = Corpus.load(tmp.resolve("corpus"), overlay);
        database = new FakeDatabase();
        List<String> variables = Fixture.fakeEngine(tmp.resolve("fake.yaml"));
        CommandAdapter adapter = CommandAdapter.load(tmp.resolve("fake.yaml"), Map.of(
                "java", variables.get(1).substring("java=".length()),
                "classpath", variables.get(3).substring("classpath=".length())));
        runner = new CaseRunner(adapter, tmp.resolve("run"), Duration.ofSeconds(60), Duration.ofSeconds(5), null,
                Expectations.none(), new Services(Map.of("mysql", database)));
    }

    @Test
    void theServiceIsSeededAndItsPlaceholdersAreFilledIn() throws IOException {
        CaseResult result = runner.run("fixture", corpus.cases().get(0));
        assertEquals(Outcome.PASSED, result.outcome(), result.message());
        assertEquals(List.of("seed CREATE TABLE t (x INT);", "release"), events);
        assertEquals("default data.nq\n# dsn jdbc:fake://db/test\n# vars jdbc:fake://db/test root []",
                Files.readString(tmp.resolve("run/DB-1/work/mapping.ttl")), "the longest placeholder is replaced first");
        assertTrue(Files.readString(corpus.cases().get(0).dir().resolve("mapping.ttl")).contains("CONNECTIONDSN"),
                "the corpus itself is never changed");
    }

    @Test
    void aSeedThatFailsFailsTheCaseWithoutRunningTheEngine() {
        CaseResult result = runner.run("fixture", corpus.cases().get(1));
        assertEquals(Outcome.FAILED, result.outcome());
        assertEquals("cannot seed fakedb from resource.sql: syntax error", result.message());
        assertEquals(List.of(), events, "a session that cannot open holds nothing");
        assertTrue(Files.notExists(tmp.resolve("run/DB-BROKEN-1/stdout.log")), "the engine did not run");
    }

    @Test
    void anUnavailableServiceSkipsTheCaseWithItsReason() {
        database.unavailable = "Docker is not available";
        CaseResult result = runner.run("fixture", corpus.cases().get(0));
        assertEquals(Outcome.SKIPPED, result.outcome());
        assertEquals("requirement unavailable: mysql (Docker is not available)", result.message());
        assertEquals(List.of(), events);
    }
}
