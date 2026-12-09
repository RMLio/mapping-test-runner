package be.ugent.idlab.knows.mtr.corpus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import be.ugent.idlab.knows.mtr.Fixture;
import be.ugent.idlab.knows.mtr.MtrException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CorpusTest {
    @TempDir
    Path tmp;

    private Path metadata(String... rows) throws IOException {
        Path dir = tmp.resolve("corpus");
        Fixture.write(dir.resolve("metadata.csv"), Fixture.HEADER + "\n" + String.join("\n", rows) + "\n");
        return dir;
    }

    private Path overlay(String yaml) throws IOException {
        Path file = tmp.resolve("overlay.yaml");
        Fixture.write(file, yaml);
        return file;
    }

    @Test
    void readsTheUpstreamColumnsWithQuotedFields() throws IOException {
        Path dir = tmp.resolve("corpus");
        Fixture.write(dir.resolve("metadata.csv"), Fixture.HEADER + "\n"
                + "RMLTC0001a-JSON,\"\"\"One column mapping, with a comma\"\"\",\"\"\"Tests: (1) a; (2) \"\"\"\"quoted\"\"\"\"\"\"\","
                + "core,http://example.com/,mapping.ttl,application/json,,,application/n-quads,,,student.json,,,"
                + "output.nq,,,false\n");
        Corpus corpus = Corpus.load(dir, null);
        Case c = corpus.cases().get(0);
        assertEquals("RMLTC0001a-JSON", c.id());
        assertEquals("One column mapping, with a comma", c.title());
        assertEquals("core", c.specification());
        assertEquals("http://example.com/", c.baseIri());
        assertEquals("mapping.ttl", c.mapping());
        assertEquals(List.of(new CaseInput("student.json", "application/json")), c.inputs());
        assertEquals(List.of(new ExpectedOutput("output.nq", "application/n-quads", true)), c.expectedOutputs());
        assertFalse(c.errorExpected());
        assertEquals(dir.toAbsolutePath().resolve("RMLTC0001a-JSON"), c.dir());
        assertEquals("corpus", corpus.name(), "without an overlay the folder name is the corpus name");
    }

    @Test
    void aColumnThatIsAbsentIsTolerated() throws IOException {
        Path dir = tmp.resolve("corpus");
        Fixture.write(dir.resolve("metadata.csv"),
                "ID,title,description,specification,mapping,input_format1,output_format1,input1,output1,error\n"
                        + "RMLSTARTC001a,t,d,http://w3id.org/rml/star/,mapping.ttl,text/csv,application/n-triples,data.csv,"
                        + "output.nt,false\n");
        Case c = Corpus.load(dir, null).cases().get(0);
        assertEquals("http://example.com/", c.baseIri(), "the overlay default applies when there is no base_iri column");
        assertEquals(List.of(new ExpectedOutput("output.nt", "application/n-triples", true)), c.expectedOutputs());
    }

    @Test
    void theOverlayDefaultBaseIriAppliesWhenTheColumnIsEmpty() throws IOException {
        Path dir = metadata(Fixture.row("A", "core", "mapping.ttl", List.of("output.nq"), false)
                .replace("http://example.com/", ""));
        Path overlay = overlay("name: n\ndefaults: {base-iri: \"http://other.example/\"}\n");
        assertEquals("http://other.example/", Corpus.load(dir, overlay).cases().get(0).baseIri());
    }

    @Test
    void outputsAreTheDefaultOutputOrLogicalTargets() throws IOException {
        Path dir = metadata(Fixture.row("A", "io", "mapping.ttl", List.of("default.nq", "dump1.nt"), false));
        Case c = Corpus.load(dir, null).cases().get(0);
        assertTrue(c.expectedOutputs().get(0).defaultOutput());
        assertFalse(c.expectedOutputs().get(1).defaultOutput());
        assertEquals("default.nq", c.defaultOutput().file());
    }

    @Test
    void anErrorCaseThatAlsoNamesAnOutputKeepsBothAndIsAnErrorCase() throws IOException {
        Path dir = metadata(Fixture.row("RMLSTC0009a", "core", "mapping.ttl", List.of("output.nq"), true));
        Case c = Corpus.load(dir, null).cases().get(0);
        assertTrue(c.errorExpected());
        assertEquals(1, c.expectedOutputs().size());
    }

    @Test
    void anAdaptationCanCorrectTheErrorFlagAndTheOutputs() throws IOException {
        Path dir = metadata(Fixture.row("RMLSTC0009a", "core", "mapping.ttl", List.of("output.nq"), true),
                Fixture.row("RMLIOREGTC0006c", "io", "mapping.ttl", List.of("output.nq"), false));
        Path overlay = overlay("""
                name: n
                cases:
                  RMLSTC0009a: {adaptation: {error: false, reason: "the output is right"}}
                  RMLIOREGTC0006c: {adaptation: {error: true, reason: "the named output does not exist", issue: "https://example.com/1", outputs: []}}
                """);
        Corpus corpus = Corpus.load(dir, overlay);
        Case positive = corpus.cases().get(0);
        assertFalse(positive.errorExpected());
        assertTrue(positive.adapted());
        assertEquals(List.of("output.nq"), positive.upstreamOutputs());
        Case negative = corpus.cases().get(1);
        assertTrue(negative.errorExpected());
        assertTrue(negative.expectedOutputs().isEmpty());
        assertEquals("https://example.com/1", negative.adaptation().issue());
        assertEquals(List.of("output.nq"), List.copyOf(negative.withheldFiles()), "an upstream output is never copied");
    }

    @Test
    void aNamedOutputThatDoesNotExistIsStillReadable() throws IOException {
        Path dir = metadata(Fixture.row("RMLIOREGTC0006c", "io", "mapping.ttl", List.of("output.nq"), false));
        Case c = Corpus.load(dir, null).cases().get(0);
        assertEquals("output.nq", c.expectedOutputs().get(0).file());
        assertFalse(Files.exists(c.expectedFile(c.expectedOutputs().get(0))));
    }

    @Test
    void anOutputFormatLikeTextCsvIsKept() throws IOException {
        Path dir = tmp.resolve("corpus");
        Fixture.write(dir.resolve("metadata.csv"), Fixture.HEADER + "\n"
                + "RMLIOREGTC0001a,t,d,io-registry,http://example.com/,mapping.ttl,text.csv,,,application/n-quads,,,"
                + "data.csv,,,output.nq,,,false\n");
        Case c = Corpus.load(dir, null).cases().get(0);
        assertEquals("text.csv", c.inputs().get(0).mediaType());
    }

    @Test
    void readsTheOverlay() throws IOException {
        Path dir = metadata(Fixture.row("A", "io", "mapping.ttl", List.of("output.nq"), false),
                Fixture.row("B", "io", "mapping.ttl", List.of("output.nq"), false),
                Fixture.row("C", "io", "mapping.ttl", List.of("output.nq"), false),
                Fixture.row("D", "io", "mapping.ttl", List.of(), true));
        Path overlay = overlay("""
                name: rml-io-registry
                source: {repo: "https://github.com/kg-construct/rml-io-registry", commit: 3fc5e764, path: test-cases}
                report-module: null
                defaults: {base-iri: "http://example.com/"}
                cases:
                  A: {requires: [mysql, internet]}
                  B: {requires: [kafka], stream: {topic: topic, messages: student.json}}
                  C: {deferred: "live DBpedia endpoint (L6)"}
                  D: {expected-error: "rer:InvalidIRI"}
                """);
        Corpus corpus = Corpus.load(dir, overlay);
        assertEquals("rml-io-registry", corpus.name());
        assertEquals(new Source("https://github.com/kg-construct/rml-io-registry", "3fc5e764", "test-cases"),
                corpus.source());
        assertNull(corpus.reportModule());
        assertEquals(List.of("internet", "mysql"), corpus.cases().get(0).requires(), "sorted by name");
        assertEquals(new StreamFeed("topic", List.of("student.json")), corpus.cases().get(1).stream());
        assertEquals("live DBpedia endpoint (L6)", corpus.cases().get(2).deferred());
        assertEquals("https://w3id.org/dre/rer#InvalidIRI", corpus.cases().get(3).expectedError());
    }

    @Test
    void anOverlayWithAReportModuleNamesIt() throws IOException {
        Path dir = metadata(Fixture.row("A", "core", "mapping.ttl", List.of("output.nq"), false));
        assertEquals("core", Corpus.load(dir, overlay("name: n\nreport-module: core\n")).reportModule());
    }

    @Test
    void unknownKeysAndValuesAreRejected() throws IOException {
        Path dir = metadata(Fixture.row("A", "core", "mapping.ttl", List.of("output.nq"), false));
        for (String yaml : List.of(
                "name: n\nreport-modul: core\n",
                "name: n\ncases:\n  A: {require: [mysql]}\n",
                "name: n\ncases:\n  A: {requires: [oracle]}\n",
                "name: n\ncases:\n  A: {adaptation: {reason: r, eror: true}}\n",
                "name: n\ncases:\n  A: {adaptation: {error: maybe, reason: r}}\n",
                "name: n\ncases:\n  A: {adaptation: {reason: r}}\n",
                "name: n\ncases:\n  A: {adaptation: {error: true}}\n",
                "name: n\ncases:\n  A: {adaptation: {reason: r, files: missing-folder}}\n",
                "name: n\ncases:\n  A: {stream: {topics: t}}\n",
                "name: n\ncases:\n  A: {stream: {topic: t}}\n",
                "name: n\ncases:\n  A: {deferred: \"\"}\n",
                "name: n\ncases:\n  A: {expected-error: \"rer:InvalidIRI\"}\n",
                "name: n\ncases:\n  A: {adaptation: {error: true, reason: r}, expected-error: \"rer:NoSuchError\"}\n",
                "name: n\ncases:\n  A: {adaptation: {error: true, reason: r}, expected-error: \"rer:Warning\"}\n",
                "name: n\ncases:\n  A: {adaptation: {error: true, reason: r}, expected-error: \"rer:Error\"}\n",
                "name: n\nsource: {repo: r}\n",
                "name: n\ndefaults: {baseiri: x}\n",
                "cases: {}\n",
                "name: n\ncases:\n  NOT-IN-METADATA: {deferred: why}\n",
                "name: n\ncases:\n  A: {deferred: why}\n  A: {deferred: again}\n")) {
            Path file = overlay(yaml);
            assertThrows(MtrException.class, () -> Corpus.load(dir, file), yaml);
        }
    }

    @Test
    void rejectsMalformedMetadata() throws IOException {
        Path dir = tmp.resolve("corpus");
        Fixture.write(dir.resolve("metadata.csv"), "title,mapping\nt,m\n");
        assertThrows(MtrException.class, () -> Corpus.load(dir, null));
        Fixture.write(dir.resolve("metadata.csv"), Fixture.HEADER + "\n"
                + Fixture.row("A", "core", "mapping.ttl", List.of(), false) + "\n"
                + Fixture.row("A", "core", "mapping.ttl", List.of(), false) + "\n");
        assertThrows(MtrException.class, () -> Corpus.load(dir, null));
        Fixture.write(dir.resolve("metadata.csv"), Fixture.HEADER + "\n"
                + Fixture.row("A", "core", "mapping.ttl", List.of(), false).replace("false", "perhaps") + "\n");
        assertThrows(MtrException.class, () -> Corpus.load(dir, null));
        Fixture.write(dir.resolve("metadata.csv"), Fixture.HEADER + "\n"
                + Fixture.row("A", "core", "", List.of(), false) + "\n");
        assertThrows(MtrException.class, () -> Corpus.load(dir, null));
        assertThrows(MtrException.class, () -> Corpus.load(tmp.resolve("no-such-corpus"), null));
    }

    @Test
    void rejectsCaseIdsThatAreUnsafeFolderNames() throws IOException {
        Path dir = tmp.resolve("corpus");
        for (String id : List.of("", ".", "..", ".hidden", "a/b", "a\\b", "a b", "../escape", "C:x", "a*b")) {
            Fixture.write(dir.resolve("metadata.csv"), Fixture.HEADER + "\n"
                    + Fixture.row(id, "core", "mapping.ttl", List.of(), false) + "\n");
            MtrException e = assertThrows(MtrException.class, () -> Corpus.load(dir, null), id);
            assertTrue(e.getMessage().contains("row 1") && e.getMessage().contains(id), e.getMessage());
        }
        Fixture.write(dir.resolve("metadata.csv"), Fixture.HEADER + "\n"
                + Fixture.row("RMLTC0001a-JSON.v2_x", "core", "mapping.ttl", List.of(), false) + "\n");
        assertEquals("RMLTC0001a-JSON.v2_x", Corpus.load(dir, null).cases().get(0).id());
    }

    @Test
    void selectsCasesByGlob() throws IOException {
        Path dir = metadata(Fixture.row("RMLTC0001a", "core", "m", List.of(), false),
                Fixture.row("RMLTC0001b", "core", "m", List.of(), false),
                Fixture.row("RMLTC0002a", "core", "m", List.of(), false),
                Fixture.row("RMLSTC0001a", "core", "m", List.of(), false));
        Corpus corpus = Corpus.load(dir, null);
        assertEquals(4, select(corpus, List.of()).size());
        assertEquals(List.of("RMLTC0001a", "RMLTC0001b", "RMLTC0002a"), select(corpus, List.of("RMLTC*")));
        assertEquals(List.of("RMLTC0001a", "RMLTC0001b"), select(corpus, List.of("RMLTC0001?")));
        assertEquals(List.of("RMLTC0001b", "RMLSTC0001a"), select(corpus, List.of("RMLSTC0001a", "*1b")),
                "several patterns select in corpus order");
        assertThrows(MtrException.class, () -> select(corpus, List.of("RMLXX*")));
        assertThrows(MtrException.class, () -> select(corpus, List.of("RMLTC0001a.")), "a dot in a glob is a literal dot");
    }

    private static List<String> select(Corpus corpus, List<String> patterns) {
        return Corpus.select(List.of(corpus), patterns).get(corpus).stream().map(Case::id).toList();
    }

    @Test
    void aPatternNeedsToMatchInOneOfSeveralCorpora() throws IOException {
        Corpus first = Corpus.load(metadata(Fixture.row("RMLTC0001a", "core", "m", List.of(), false)), null);
        Path otherDir = tmp.resolve("other");
        Fixture.write(otherDir.resolve("metadata.csv"), Fixture.HEADER + "\n"
                + Fixture.row("RMLIOTC0001a", "io", "m", List.of(), false) + "\n");
        Corpus second = Corpus.load(otherDir, null);
        var selected = Corpus.select(List.of(first, second), List.of("RMLTC*"));
        assertEquals(1, selected.get(first).size());
        assertEquals(List.of(), selected.get(second));
        assertThrows(MtrException.class, () -> Corpus.select(List.of(first, second), List.of("RMLTC*", "NONE*")));
    }

    @Test
    void requirementsAreDerivedFromTheMappingAndAddedToTheOverlay() throws IOException {
        Path dir = metadata(Fixture.row("A", "io", "mapping.ttl", List.of(), false),
                Fixture.row("B", "io", "mapping.ttl", List.of(), false));
        Fixture.write(dir.resolve("A/mapping.ttl"), """
                @prefix d2rq: <http://www.wiwiss.fu-berlin.de/suhl/bizer/D2RQ/0.1#> .
                <#DB> d2rq:jdbcDSN "CONNECTIONDSN"; d2rq:jdbcDriver "org.postgresql.Driver" .
                """);
        Fixture.write(dir.resolve("B/mapping.ttl"), "this is not Turtle");
        Fixture.write(tmp.resolve("adapted/B/mapping.ttl"), """
                @prefix dcat: <http://www.w3.org/ns/dcat#> .
                <#S> dcat:downloadURL <https://example.org/data.json> .
                """);
        Corpus corpus = Corpus.load(dir, overlay("""
                name: n
                cases:
                  A: {requires: [mysql]}
                  B: {adaptation: {reason: r, files: adapted/B}}
                """));
        assertEquals(List.of("mysql", "postgresql"), corpus.cases().get(0).requires());
        assertEquals(List.of("internet"), corpus.cases().get(1).requires(), "derived from the adapted mapping");
    }

    @Test
    void checkReportsAMissingFolderOrMapping() throws IOException {
        Path dir = metadata(Fixture.row("A", "core", "mapping.ttl", List.of(), false));
        Corpus corpus = Corpus.load(dir, null);
        assertThrows(MtrException.class, () -> corpus.check(corpus.cases()));
        Fixture.write(dir.resolve("A/other.txt"), "x");
        assertThrows(MtrException.class, () -> corpus.check(corpus.cases()));
        Fixture.write(dir.resolve("A/mapping.ttl"), "x");
        corpus.check(corpus.cases());
    }
}
