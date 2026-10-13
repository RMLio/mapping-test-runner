package be.ugent.idlab.knows.mtr.compare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.jena.sparql.core.DatasetGraph;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DatasetComparatorTest {
    private static final String XSD = "http://www.w3.org/2001/XMLSchema#";

    @TempDir
    Path dir;

    private DatasetGraph quads(String nquads) throws IOException {
        Path file = Files.createTempFile(dir, "data", ".nq");
        Files.writeString(file, nquads, StandardCharsets.UTF_8);
        return RdfFiles.load(file, null).dataset();
    }

    private Comparison compare(String expected, String actual) throws IOException {
        return DatasetComparator.compare(quads(expected), quads(actual));
    }

    private void assertEqual(String expected, String actual) throws IOException {
        Comparison comparison = compare(expected, actual);
        assertTrue(comparison.equal(), comparison.diff());
        assertEquals("", comparison.diff());
    }

    private void assertDifferent(String expected, String actual) throws IOException {
        assertFalse(compare(expected, actual).equal());
    }

    @Test
    void identicalDatasetsAreEqualWhateverTheOrder() throws IOException {
        assertEqual("<http://a> <http://p> <http://b> .\n<http://a> <http://q> \"x\" <http://g> .\n",
                "<http://a> <http://q> \"x\" <http://g> .\n<http://a> <http://p> <http://b> .\n");
    }

    @Test
    void duplicatesDoNotMatterAndAreCounted() throws IOException {
        Path file = dir.resolve("dup.nq");
        Files.writeString(file, "<http://a> <http://p> <http://b> .\n<http://a> <http://p> <http://b> .\n");
        RdfFiles.Loaded loaded = RdfFiles.load(file, null);
        assertEquals(1, loaded.duplicates());
        assertTrue(DatasetComparator.compare(quads("<http://a> <http://p> <http://b> .\n"), loaded.dataset()).equal());
    }

    @Test
    void differentIrisGiveAnExactDiff() throws IOException {
        Comparison comparison = compare("<http://a> <http://p> <http://b> .\n", "<http://a> <http://p> <http://c> .\n");
        assertFalse(comparison.equal());
        assertTrue(comparison.diff().contains("missing quads (expected, not in the output): 1\n"
                + "  <http://a> <http://p> <http://b> ."), comparison.diff());
        assertTrue(comparison.diff().contains("extra quads (in the output, not expected): 1\n"
                + "  <http://a> <http://p> <http://c> ."), comparison.diff());
    }

    @Test
    void namedGraphsAreMatchedByName() throws IOException {
        assertEqual("<http://a> <http://p> <http://b> <http://g1> .\n", "<http://a> <http://p> <http://b> <http://g1> .\n");
        assertDifferent("<http://a> <http://p> <http://b> <http://g1> .\n",
                "<http://a> <http://p> <http://b> <http://g2> .\n");
    }

    @Test
    void theDefaultGraphMatchesOnlyTheDefaultGraph() throws IOException {
        assertDifferent("<http://a> <http://p> <http://b> .\n", "<http://a> <http://p> <http://b> <http://g> .\n");
        assertDifferent("<http://a> <http://p> <http://b> .\n",
                "<http://a> <http://p> <http://b> <http://www.w3.org/ns/r2rml#defaultGraph> .\n");
    }

    @Test
    void blankNodesMatchUnderAnyLabels() throws IOException {
        assertEqual("_:x <http://p> _:y .\n_:y <http://p> \"1\" .\n", "_:b2 <http://p> _:b1 .\n_:b1 <http://p> \"1\" .\n");
    }

    @Test
    void blankNodesMustKeepTheirStructure() throws IOException {
        assertDifferent("_:x <http://p> _:y .\n_:y <http://p> \"1\" .\n", "_:x <http://p> _:y .\n_:z <http://p> \"1\" .\n");
        assertDifferent("_:x <http://p> <http://o> .\n_:x <http://q> <http://o> .\n",
                "_:x <http://p> <http://o> .\n_:y <http://q> <http://o> .\n");
    }

    @Test
    void aBlankNodeNeverMatchesAnIriOrALiteral() throws IOException {
        assertDifferent("_:b <http://p> <http://o> .\n", "<http://b> <http://p> <http://o> .\n");
        assertDifferent("<http://s> <http://p> _:b .\n", "<http://s> <http://p> \"b\" .\n");
    }

    @Test
    void oneBlankNodeMappingHoldsAcrossGraphs() throws IOException {
        String shared = "_:b <http://p> <http://o> <http://g1> .\n_:b <http://p> <http://o> <http://g2> .\n";
        String separate = "_:b <http://p> <http://o> <http://g1> .\n_:c <http://p> <http://o> <http://g2> .\n";
        assertEqual(shared, "_:k <http://p> <http://o> <http://g1> .\n_:k <http://p> <http://o> <http://g2> .\n");
        assertDifferent(shared, separate);
        assertDifferent(separate, shared);
    }

    @Test
    void blankGraphNamesShareTheMapping() throws IOException {
        String expected = "<http://a> <http://p> _:b _:g .\n_:g <http://q> _:b <http://x> .\n";
        assertEqual(expected, "<http://a> <http://p> _:k _:h .\n_:h <http://q> _:k <http://x> .\n");
        assertDifferent(expected, "<http://a> <http://p> _:k _:h .\n_:z <http://q> _:k <http://x> .\n");
    }

    @Test
    void blankNodeDifferencesAreReportedAsCountsPerGraphWithSamples() throws IOException {
        Comparison comparison = compare("_:a <http://p> \"1\" .\n_:b <http://p> \"2\" <http://g> .\n",
                "_:a <http://p> \"1\" .\n_:b <http://p> \"3\" <http://g> .\n");
        assertFalse(comparison.equal());
        String diff = comparison.diff();
        assertTrue(diff.contains("quads with blank nodes: 2 expected, 2 in the output"), diff);
        assertTrue(diff.contains("  default graph: 1 expected, 1 in the output"), diff);
        assertTrue(diff.contains("  <http://g>: 1 expected, 1 in the output"), diff);
        assertTrue(diff.contains("expected samples:\n  _:b0 <http://p> \"1\" ."), diff);
        assertTrue(diff.contains("output samples:"), diff);
    }

    @Test
    void literalsAreComparedAsTerms() throws IOException {
        String lexical = "<http://a> <http://p> \"%s\"^^<" + XSD + "%s> .\n";
        assertEqual(lexical.formatted("1", "integer"), lexical.formatted("1", "integer"));
        assertDifferent(lexical.formatted("01", "integer"), lexical.formatted("1", "integer"));
        assertDifferent(lexical.formatted("1", "int"), lexical.formatted("1", "integer"));
        assertDifferent(lexical.formatted("1.0", "double"), lexical.formatted("1.00", "double"));
        assertDifferent("<http://a> <http://p> \"1\" .\n", lexical.formatted("1", "integer"));
    }

    @Test
    void aPlainLiteralIsAnXsdString() throws IOException {
        assertEqual("<http://a> <http://p> \"x\" .\n", "<http://a> <http://p> \"x\"^^<" + XSD + "string> .\n");
    }

    @Test
    void languageTagsIgnoreCase() throws IOException {
        assertEqual("<http://a> <http://p> \"x\"@EN-us .\n", "<http://a> <http://p> \"x\"@en-US .\n");
        assertDifferent("<http://a> <http://p> \"x\"@en .\n", "<http://a> <http://p> \"x\"@nl .\n");
        assertDifferent("<http://a> <http://p> \"x\"@en .\n", "<http://a> <http://p> \"x\" .\n");
    }

    @Test
    void baseDirectionMustBeEqual() throws IOException {
        assertEqual("<http://a> <http://p> \"x\"@ar--rtl .\n", "<http://a> <http://p> \"x\"@ar--rtl .\n");
        assertDifferent("<http://a> <http://p> \"x\"@ar--rtl .\n", "<http://a> <http://p> \"x\"@ar--ltr .\n");
        assertDifferent("<http://a> <http://p> \"x\"@ar--rtl .\n", "<http://a> <http://p> \"x\"@ar .\n");
    }

    @Test
    void groundTripleTermsAreComparedByStructure() throws IOException {
        String term = "<http://s> <http://q> <<( <http://a> <http://p> %s )>> .\n";
        assertEqual(term.formatted("<http://o>"), term.formatted("<http://o>"));
        assertDifferent(term.formatted("<http://o>"), term.formatted("<http://o2>"));
        assertDifferent(term.formatted("\"1\"^^<" + XSD + "integer>"), term.formatted("\"01\"^^<" + XSD + "integer>"));
    }

    @Test
    void blankNodesInsideTripleTermsAreMapped() throws IOException {
        String term = "<http://s> <http://q> <<( %s <http://p> <http://o> )>> .\n";
        assertEqual(term.formatted("_:a"), term.formatted("_:z"));
        assertDifferent(term.formatted("_:a"), term.formatted("<http://a>"));
        assertDifferent(term.formatted("_:a"), "<http://s> <http://q> <<( _:a <http://p> <http://o2> )>> .\n");
    }

    @Test
    void blankNodesInsideTripleTermsAreSharedWithTheRestOfTheDataset() throws IOException {
        String expected = "_:a <http://r> \"1\" .\n<http://s> <http://q> <<( _:a <http://p> <http://o> )>> .\n";
        assertEqual(expected, "_:c <http://r> \"1\" .\n<http://s> <http://q> <<( _:c <http://p> <http://o> )>> .\n");
        assertDifferent(expected, "_:c <http://r> \"1\" .\n<http://s> <http://q> <<( _:d <http://p> <http://o> )>> .\n");
    }

    @Test
    void nestedTripleTermsWithBlankNodesAreMapped() throws IOException {
        String term = "<http://s> <http://q> <<( <http://a> <http://p> <<( %s <http://p> <http://o> )>> )>> .\n";
        assertEqual(term.formatted("_:a"), term.formatted("_:b"));
        assertDifferent(term.formatted("_:a"), term.formatted("<http://a>"));
    }

    @Test
    void aTripleTermIsNotItsContent() throws IOException {
        assertDifferent("<http://s> <http://q> <<( <http://a> <http://p> <http://o> )>> .\n",
                "<http://s> <http://q> <http://o> .\n");
    }

    @Test
    void anEmptyDatasetMatchesAnEmptyOne() throws IOException {
        assertEqual("", "\n");
        assertTrue(DatasetComparator.compare(quads(""), RdfFiles.empty().dataset()).equal());
        assertDifferent("", "<http://a> <http://p> <http://b> .\n");
    }

    @Test
    void theDiffIsTruncated() throws IOException {
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 500; i++) {
            many.append("<http://a> <http://p> <http://example.com/object/with/a/rather/long/path/").append(i).append("> .\n");
        }
        Comparison comparison = compare(many.toString(), "");
        assertFalse(comparison.equal());
        assertTrue(comparison.diff().contains("missing quads (expected, not in the output): 500"));
        assertTrue(comparison.diff().contains("... 480 more"));
        assertTrue(comparison.diff().length() <= 4100);
    }
}
