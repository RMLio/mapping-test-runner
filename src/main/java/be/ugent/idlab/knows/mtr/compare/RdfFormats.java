package be.ugent.idlab.knows.mtr.compare;

import java.util.Locale;
import java.util.Map;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFLanguages;

/** Maps media types and file names to RDF syntaxes. */
final class RdfFormats {
    private static final Map<String, Lang> BY_MEDIA_TYPE = Map.of(
            "application/n-quads", Lang.NQUADS,
            "application/n-triples", Lang.NTRIPLES,
            "text/turtle", Lang.TURTLE,
            "application/trig", Lang.TRIG,
            "application/ld+json", Lang.JSONLD,
            "application/rdf+xml", Lang.RDFXML,
            "application/rdf+json", Lang.RDFJSON,
            "text/n3", Lang.N3);

    private static final Map<String, Lang> BY_EXTENSION = Map.of(
            "nq", Lang.NQUADS,
            "nt", Lang.NTRIPLES,
            "ttl", Lang.TURTLE,
            "trig", Lang.TRIG,
            "jsonld", Lang.JSONLD,
            "rdfxml", Lang.RDFXML,
            "rdfjson", Lang.RDFJSON,
            "n3", Lang.N3);

    private RdfFormats() {
    }

    /** Returns the syntax of a media type, or null when it is empty or not an RDF syntax. */
    static Lang forMediaType(String mediaType) {
        if (mediaType == null || mediaType.isBlank()) {
            return null;
        }
        String bare = mediaType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        Lang lang = BY_MEDIA_TYPE.get(bare);
        return lang != null ? lang : RDFLanguages.contentTypeToLang(bare);
    }

    /** Returns the syntax of a file name's extension, or null when unknown. */
    static Lang forFileName(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0) {
            return null;
        }
        String extension = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        Lang lang = BY_EXTENSION.get(extension);
        return lang != null ? lang : RDFLanguages.fileExtToLang(extension);
    }
}
