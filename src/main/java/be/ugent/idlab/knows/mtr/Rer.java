package be.ugent.idlab.knows.mtr;

import be.ugent.idlab.knows.mtr.compare.RdfFiles;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.graph.GraphFactory;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;

/**
 * The error classes of the RML Execution Report vocabulary (https://w3id.org/dre/rer), read from the copy in the jar,
 * and the errors an engine's RER report holds.
 */
public final class Rer {
    /** The namespace of the vocabulary. */
    public static final String NS = "https://w3id.org/dre/rer#";
    private static final String PREFIX = "rer:";
    private static final Node HAS_ERROR = NodeFactory.createURI(NS + "hasError");
    private static final String ERROR = NS + "Error";
    /** Each class of the vocabulary with all its superclasses, itself included. */
    private static final Map<String, Set<String>> SUPERCLASSES = superclasses();

    private Rer() {
    }

    /**
     * Returns the IRI of an error class below {@code rer:Error}, written as {@code rer:Name}.
     *
     * @param curie the class, {@code rer:Name} or a full IRI
     * @param where where the name is written, for the error message
     * @return the IRI
     * @throws MtrException when the name is no error class of the vocabulary
     */
    public static String errorClass(String curie, String where) {
        String iri = curie.startsWith(PREFIX) ? NS + curie.substring(PREFIX.length()) : curie;
        if (iri.equals(ERROR) || !isA(iri, ERROR)) {
            throw new MtrException(where + ": '" + curie + "' is no error class below rer:Error in the RER vocabulary");
        }
        return iri;
    }

    /** Returns an IRI of the vocabulary as {@code rer:Name}, any other IRI as it is. */
    public static String curie(String iri) {
        return iri.startsWith(NS) ? PREFIX + iri.substring(NS.length()) : iri;
    }

    /** Returns whether a class is the other class or one of its subclasses. */
    public static boolean isA(String iri, String superclass) {
        return SUPERCLASSES.getOrDefault(iri, Set.of()).contains(superclass);
    }

    /**
     * Returns the RER classes of the errors that a report links with {@code rer:hasError}, in every graph, sorted.
     * A class of another vocabulary is left out; a class of the RER namespace that this copy lacks is kept.
     *
     * @param report the report file, in any RDF syntax the file extension names
     * @return the class IRIs
     * @throws be.ugent.idlab.knows.mtr.compare.RdfParseException when the report cannot be read
     */
    public static List<String> reportedErrors(Path report) {
        DatasetGraph dataset = RdfFiles.load(report, null).dataset();
        Set<String> classes = new TreeSet<>();
        dataset.find(Node.ANY, Node.ANY, HAS_ERROR, Node.ANY).forEachRemaining(error ->
                dataset.find(Node.ANY, error.getObject(), RDF.type.asNode(), Node.ANY).forEachRemaining(type -> {
                    if (type.getObject().isURI() && type.getObject().getURI().startsWith(NS)) {
                        classes.add(type.getObject().getURI());
                    }
                }));
        return List.copyOf(classes);
    }

    private static Map<String, Set<String>> superclasses() {
        Graph graph = GraphFactory.createDefaultGraph();
        try (InputStream in = Objects.requireNonNull(Rer.class.getResourceAsStream("/vocabularies/rer.ttl"))) {
            RDFParser.source(in).lang(Lang.TURTLE).parse(graph);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Map<String, Set<String>> parents = new HashMap<>();
        graph.find(Node.ANY, RDFS.subClassOf.asNode(), Node.ANY).forEachRemaining(t -> {
            if (t.getSubject().isURI() && t.getObject().isURI()) {
                parents.computeIfAbsent(t.getSubject().getURI(), k -> new HashSet<>()).add(t.getObject().getURI());
            }
        });
        Map<String, Set<String>> closure = new HashMap<>();
        Set<String> classes = new HashSet<>(parents.keySet());
        parents.values().forEach(classes::addAll);
        for (String c : classes) {
            Set<String> all = new HashSet<>();
            Deque<String> todo = new ArrayDeque<>(List.of(c));
            while (!todo.isEmpty()) {
                String next = todo.pop();
                if (all.add(next)) {
                    todo.addAll(parents.getOrDefault(next, Set.of()));
                }
            }
            closure.put(c, Set.copyOf(all));
        }
        return Map.copyOf(closure);
    }
}
