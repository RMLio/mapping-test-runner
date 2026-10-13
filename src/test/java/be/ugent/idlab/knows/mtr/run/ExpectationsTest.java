package be.ugent.idlab.knows.mtr.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import be.ugent.idlab.knows.mtr.Fixture;
import be.ugent.idlab.knows.mtr.MtrException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ExpectationsTest {
    @TempDir
    Path tmp;

    private Path file(String content) throws IOException {
        Path file = tmp.resolve("expected-results.csv");
        Fixture.write(file, content);
        return file;
    }

    @Test
    void readsTheListedCasesAndExpectsTheRestToPass() throws IOException {
        Expectations expectations = Expectations.read(file("""
                testcase_id,status,notes
                RMLTC0027b-JSON,failed,awaiting rml-core#72
                RMLTTC0002a,failed,"logical targets: 4.1l, see notes"
                RMLIOREGTC0010a,inapplicable,MQTT deferred (Scope)
                RMLTC0001a,failed
                """));
        assertEquals(new Expectation(Expectation.Status.FAILED, "awaiting rml-core#72"),
                expectations.of("RMLTC0027b-JSON"));
        assertEquals("logical targets: 4.1l, see notes", expectations.of("RMLTTC0002a").notes());
        assertEquals(Expectation.Status.INAPPLICABLE, expectations.of("RMLIOREGTC0010a").status());
        assertEquals("", expectations.of("RMLTC0001a").notes());
        assertEquals(Expectation.PASS, expectations.of("RMLTC0099"));
        assertEquals(Set.of("RMLTC0027b-JSON", "RMLTTC0002a", "RMLIOREGTC0010a", "RMLTC0001a"), expectations.ids());
        assertEquals(Expectation.PASS, Expectations.none().of("anything"));
    }

    @Test
    void rejectsMalformedFiles() throws IOException {
        for (String content : List.of(
                "id,status,notes\nA,failed,x\n",
                "testcase_id,state\nA,failed\n",
                "testcase_id,status,notes\nA,passed,x\n",
                "testcase_id,status,notes\nA,skipped,x\n",
                "testcase_id,status,notes\nA,failed,x\nA,failed,y\n",
                "testcase_id,status,notes\n,failed,x\n")) {
            Path file = file(content);
            assertThrows(MtrException.class, () -> Expectations.read(file), content);
        }
        assertThrows(MtrException.class, () -> Expectations.read(tmp.resolve("missing.csv")));
    }

    @Test
    void aCaseThatDoesWorseThanExpectedIsARegression() {
        Expectation passes = Expectation.PASS;
        assertEquals(Verdict.MET, passes.verdict(Outcome.PASSED));
        for (Outcome outcome : List.of(Outcome.FAILED, Outcome.ERROR, Outcome.NO_ERROR, Outcome.TIMEOUT)) {
            assertEquals(Verdict.REGRESSION, passes.verdict(outcome), outcome.value());
        }
    }

    @Test
    void aCaseThatDoesBetterThanExpectedIsAnUnexpectedPass() {
        Expectation fails = new Expectation(Expectation.Status.FAILED, "known");
        assertEquals(Verdict.UNEXPECTED_PASS, fails.verdict(Outcome.PASSED));
        for (Outcome outcome : List.of(Outcome.FAILED, Outcome.ERROR, Outcome.NO_ERROR, Outcome.TIMEOUT)) {
            assertEquals(Verdict.MET, fails.verdict(outcome), outcome.value());
        }
    }

    @Test
    void aSkippedOrInapplicableCaseIsNotJudged() {
        for (Expectation expectation : List.of(Expectation.PASS, new Expectation(Expectation.Status.FAILED, ""),
                new Expectation(Expectation.Status.INAPPLICABLE, ""))) {
            assertEquals(Verdict.MET, expectation.verdict(Outcome.SKIPPED));
            assertEquals(Verdict.MET, expectation.verdict(Outcome.INAPPLICABLE));
        }
    }
}
