package be.ugent.idlab.knows.mtr.corpus;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.riot.RiotException;
import org.apache.jena.riot.system.ErrorHandlerFactory;
import org.apache.jena.riot.system.StreamRDFBase;

/**
 * Derives the services a case needs from its mapping: the database of a D2RQ source, and the scheme of the URL of an
 * access description (DCAT, Web of Things, CSVW, SPARQL endpoint). The overlay adds what cannot be derived.
 */
public final class Requirements {
    private static final String D2RQ = "http://www.wiwiss.fu-berlin.de/suhl/bizer/D2RQ/0.1#";
    private static final Set<String> DATABASE_PROPERTIES = Set.of(D2RQ + "jdbcDriver", D2RQ + "jdbcDSN");
    private static final Set<String> URL_PROPERTIES = Set.of(
            "http://www.w3.org/ns/dcat#downloadURL",
            "http://www.w3.org/ns/dcat#accessURL",
            "https://www.w3.org/2019/wot/hypermedia#hasTarget",
            "http://www.w3.org/ns/csvw#url",
            "http://www.w3.org/ns/sparql-service-description#endpoint");
    /** A JDBC driver class or DSN prefix, and the database it needs. */
    private static final Map<String, String> DATABASES = Map.of(
            "com.mysql.", "mysql", "jdbc:mysql:", "mysql",
            "org.postgresql.", "postgresql", "jdbc:postgresql:", "postgresql",
            "com.microsoft.sqlserver.", "sqlserver", "jdbc:sqlserver:", "sqlserver");
    /** A URL scheme and the service it needs. */
    private static final Map<String, String> SCHEMES = Map.of(
            "http:", "internet", "https:", "internet", "kafka:", "kafka", "mqtt:", "mqtt", "ws:", "websocket",
            "wss:", "websocket");

    private Requirements() {
    }

    /**
     * Derives the services that a mapping needs.
     *
     * @param mapping the mapping as Turtle; a mapping that does not parse (as in some error cases) needs nothing
     * @return the service names, sorted
     */
    public static Set<String> derive(String mapping) {
        Set<String> services = new TreeSet<>();
        try {
            RDFParser.fromString(mapping, Lang.TURTLE).base("urn:x-mtr:base:")
                    .errorHandler(ErrorHandlerFactory.errorHandlerNoWarnings).parse(new StreamRDFBase() {
                        @Override
                        public void triple(Triple triple) {
                            String predicate = triple.getPredicate().getURI();
                            String value = text(triple.getObject());
                            if (value == null) {
                                return;
                            }
                            if (DATABASE_PROPERTIES.contains(predicate)) {
                                DATABASES.forEach((prefix, service) -> {
                                    if (value.startsWith(prefix)) {
                                        services.add(service);
                                    }
                                });
                            } else if (URL_PROPERTIES.contains(predicate)) {
                                String lower = value.toLowerCase(Locale.ROOT);
                                SCHEMES.forEach((scheme, service) -> {
                                    if (lower.startsWith(scheme)) {
                                        services.add(service);
                                    }
                                });
                            }
                        }
                    });
        } catch (RiotException e) {
            return new TreeSet<>();
        }
        return services;
    }

    private static String text(Node node) {
        if (node.isURI()) {
            return node.getURI();
        }
        return node.isLiteral() ? node.getLiteralLexicalForm() : null;
    }
}
