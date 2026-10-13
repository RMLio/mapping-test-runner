package be.ugent.idlab.knows.mtr.compare;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import org.apache.jena.atlas.lib.tuple.Tuple;
import org.apache.jena.atlas.lib.tuple.TupleFactory;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.graph.Triple;
import org.apache.jena.riot.out.NodeFmtLib;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.util.IsoMatcher;

/**
 * Compares two datasets by isomorphism: graphs are matched by name, and one blank node mapping holds across all
 * graphs, blank graph names and the blank nodes inside triple terms included. Literals are compared as terms.
 *
 * <p>Quads without blank nodes are compared as sets, which also yields an exact diff. The quads with blank nodes go
 * to Jena's {@link IsoMatcher}. Jena compares a triple term as one node, so a triple term that contains a blank node
 * is first encoded as a blank node with one quad per component.
 */
public final class DatasetComparator {
    private static final int MAX_LISTED_QUADS = 20;
    private static final int MAX_SAMPLES = 3;
    private static final int MAX_DIFF_LENGTH = 4000;

    private static final Node ENCODING_GRAPH = NodeFactory.createURI("urn:x-mtr:triple-term");
    private static final Node[] ENCODING_PARTS = {
            NodeFactory.createURI("urn:x-mtr:subject"),
            NodeFactory.createURI("urn:x-mtr:predicate"),
            NodeFactory.createURI("urn:x-mtr:object")};

    private DatasetComparator() {
    }

    /**
     * Compares two datasets.
     *
     * @param expected the expected dataset
     * @param actual   the dataset to judge
     * @return whether they are isomorphic, and if not, the difference
     */
    public static Comparison compare(DatasetGraph expected, DatasetGraph actual) {
        Split expectedQuads = Split.of(expected);
        Split actualQuads = Split.of(actual);
        Set<Quad> missing = minus(expectedQuads.ground, actualQuads.ground);
        Set<Quad> extra = minus(actualQuads.ground, expectedQuads.ground);
        boolean blankMatch = expectedQuads.blank.size() == actualQuads.blank.size()
                && IsoMatcher.isomorphicTuples(encode(expectedQuads.blank), encode(actualQuads.blank));
        if (missing.isEmpty() && extra.isEmpty() && blankMatch) {
            return Comparison.EQUAL;
        }
        return new Comparison(false, describe(missing, extra, blankMatch ? null : expectedQuads.blank,
                actualQuads.blank));
    }

    /** The quads of a dataset, split by whether they contain a blank node (also inside a triple term). */
    private record Split(Set<Quad> ground, List<Quad> blank) {
        static Split of(DatasetGraph dataset) {
            Set<Quad> ground = new HashSet<>();
            List<Quad> blank = new ArrayList<>();
            dataset.find().forEachRemaining(q -> (hasBlank(q) ? blank : ground).add(q));
            return new Split(ground, blank);
        }
    }

    private static boolean hasBlank(Quad quad) {
        return hasBlank(quad.getGraph()) || hasBlank(quad.getSubject()) || hasBlank(quad.getPredicate())
                || hasBlank(quad.getObject());
    }

    private static boolean hasBlank(Node node) {
        if (node.isTripleTerm()) {
            Triple triple = node.getTriple();
            return hasBlank(triple.getSubject()) || hasBlank(triple.getPredicate()) || hasBlank(triple.getObject());
        }
        return node.isBlank();
    }

    private static Set<Quad> minus(Set<Quad> from, Set<Quad> other) {
        Set<Quad> result = new LinkedHashSet<>(from);
        result.removeAll(other);
        return result;
    }

    private static List<Tuple<Node>> encode(List<Quad> quads) {
        List<Tuple<Node>> tuples = new ArrayList<>();
        Map<Triple, Node> encodedTerms = new HashMap<>();
        for (Quad q : quads) {
            tuples.add(TupleFactory.tuple(q.getGraph(), encode(q.getSubject(), tuples, encodedTerms),
                    encode(q.getPredicate(), tuples, encodedTerms), encode(q.getObject(), tuples, encodedTerms)));
        }
        return tuples;
    }

    /** Replaces a triple term that contains a blank node by a blank node described by extra tuples. */
    private static Node encode(Node node, List<Tuple<Node>> tuples, Map<Triple, Node> encodedTerms) {
        if (!node.isTripleTerm() || !hasBlank(node)) {
            return node;
        }
        Triple triple = node.getTriple();
        Node existing = encodedTerms.get(triple);
        if (existing != null) {
            return existing;
        }
        Node encoded = NodeFactory.createBlankNode();
        encodedTerms.put(triple, encoded);
        Node[] parts = {triple.getSubject(), triple.getPredicate(), triple.getObject()};
        for (int i = 0; i < parts.length; i++) {
            tuples.add(TupleFactory.tuple(ENCODING_GRAPH, encoded, ENCODING_PARTS[i],
                    encode(parts[i], tuples, encodedTerms)));
        }
        return encoded;
    }

    private static String describe(Set<Quad> missing, Set<Quad> extra, List<Quad> expectedBlank,
            List<Quad> actualBlank) {
        StringBuilder out = new StringBuilder();
        list(out, "missing quads (expected, not in the output)", missing);
        list(out, "extra quads (in the output, not expected)", extra);
        if (expectedBlank != null) {
            out.append("quads with blank nodes: ").append(expectedBlank.size()).append(" expected, ")
                    .append(actualBlank.size()).append(" in the output, and they are not isomorphic\n");
            Map<String, int[]> perGraph = new TreeMap<>();
            expectedBlank.forEach(q -> perGraph.computeIfAbsent(graphLabel(q), k -> new int[2])[0]++);
            actualBlank.forEach(q -> perGraph.computeIfAbsent(graphLabel(q), k -> new int[2])[1]++);
            perGraph.forEach((graph, counts) -> out.append("  ").append(graph).append(": ").append(counts[0])
                    .append(" expected, ").append(counts[1]).append(" in the output\n"));
            samples(out, "expected", expectedBlank);
            samples(out, "output", actualBlank);
        }
        if (out.length() > MAX_DIFF_LENGTH) {
            out.setLength(MAX_DIFF_LENGTH);
            out.append("\n... (truncated)");
        }
        return out.toString().stripTrailing();
    }

    private static String graphLabel(Quad quad) {
        Node graph = quad.getGraph();
        if (Quad.isDefaultGraph(graph)) {
            return "default graph";
        }
        return graph.isBlank() ? "blank-node graph names" : NodeFmtLib.strNT(graph);
    }

    private static void list(StringBuilder out, String title, Set<Quad> quads) {
        if (quads.isEmpty()) {
            return;
        }
        out.append(title).append(": ").append(quads.size()).append('\n');
        List<String> lines = quads.stream().map(q -> format(q, sequentialLabels())).sorted().toList();
        lines.stream().limit(MAX_LISTED_QUADS).forEach(l -> out.append("  ").append(l).append('\n'));
        if (lines.size() > MAX_LISTED_QUADS) {
            out.append("  ... ").append(lines.size() - MAX_LISTED_QUADS).append(" more\n");
        }
    }

    private static void samples(StringBuilder out, String side, List<Quad> quads) {
        if (quads.isEmpty()) {
            return;
        }
        out.append(side).append(" samples:\n");
        Function<Node, String> labels = sequentialLabels();
        quads.stream().sorted(Comparator.comparing(DatasetComparator::sortKey)).limit(MAX_SAMPLES)
                .forEach(q -> out.append("  ").append(format(q, labels)).append('\n'));
    }

    /** Orders quads without depending on the arbitrary blank node labels. */
    private static String sortKey(Quad quad) {
        return format(quad, node -> "");
    }

    /** Formats a quad as N-Quads, naming blank nodes with the given function. */
    private static String format(Quad quad, Function<Node, String> blankLabel) {
        StringBuilder line = new StringBuilder();
        line.append(term(quad.getSubject(), blankLabel)).append(' ').append(term(quad.getPredicate(), blankLabel))
                .append(' ').append(term(quad.getObject(), blankLabel));
        if (!Quad.isDefaultGraph(quad.getGraph())) {
            line.append(' ').append(term(quad.getGraph(), blankLabel));
        }
        return line.append(" .").toString();
    }

    /** Names the blank nodes b0, b1, ... in order of appearance. */
    private static Function<Node, String> sequentialLabels() {
        Map<Node, String> labels = new HashMap<>();
        return node -> labels.computeIfAbsent(node, n -> "b" + labels.size());
    }

    private static String term(Node node, Function<Node, String> blankLabel) {
        if (node.isBlank()) {
            return "_:" + blankLabel.apply(node);
        }
        if (node.isTripleTerm()) {
            Triple t = node.getTriple();
            return "<<( " + term(t.getSubject(), blankLabel) + " " + term(t.getPredicate(), blankLabel)
                    + " " + term(t.getObject(), blankLabel) + " )>>";
        }
        return NodeFmtLib.strNT(node);
    }
}
