package be.ugent.idlab.knows.mtr.compare;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream;
import org.apache.jena.atlas.iterator.Iter;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.riot.RiotException;
import org.apache.jena.riot.lang.StreamRDFCounting;
import org.apache.jena.riot.system.ErrorHandler;
import org.apache.jena.riot.system.StreamRDFLib;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;

/**
 * Reads RDF files into datasets. A file is read by the syntax of its media type, else of its extension;
 * {@code .gz}, {@code .zip}, {@code .tar.gz} and {@code .tar.xz} files are unpacked first, and each entry is
 * read as a document of its own, in UTF-8 or, after a UTF-16 byte order mark, UTF-16. Blank node labels are not
 * kept, and values are not canonicalised.
 */
public final class RdfFiles {
    private static final String BASE = "urn:x-mtr:base:";

    /** Turns syntax errors into exceptions and ignores warnings. */
    private static final ErrorHandler FAIL_ON_ERRORS = new ErrorHandler() {
        @Override
        public void warning(String message, long line, long col) {
            // warnings do not affect the comparison
        }

        @Override
        public void error(String message, long line, long col) {
            throw new RiotException("line " + line + ", column " + col + ": " + message);
        }

        @Override
        public void fatal(String message, long line, long col) {
            error(message, line, col);
        }
    };

    private RdfFiles() {
    }

    /**
     * A dataset read from a file.
     *
     * @param dataset    the quads
     * @param duplicates the number of statements in the file that repeat another statement
     */
    public record Loaded(DatasetGraph dataset, long duplicates) {
    }

    /** Returns an empty dataset, for an output file that does not exist. */
    public static Loaded empty() {
        return new Loaded(DatasetGraphFactory.create(), 0);
    }

    /**
     * Reads a file.
     *
     * @param file      the file, possibly compressed
     * @param mediaType the media type of its content, or null to go by the file extension
     * @return the dataset and its duplicate count
     * @throws RdfParseException when the file cannot be read or unpacked, the syntax is unknown or the content is
     *                           invalid
     */
    public static Loaded load(Path file, String mediaType) {
        Accumulator result = new Accumulator();
        String name = String.valueOf(file.getFileName());
        String lower = name.toLowerCase(Locale.ROOT);
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(file))) {
            if (lower.endsWith(".tar.gz") || lower.endsWith(".tgz")) {
                readTar(new GZIPInputStream(raw), mediaType, result);
            } else if (lower.endsWith(".tar.xz")) {
                readTar(new XZCompressorInputStream(raw), mediaType, result);
            } else if (lower.endsWith(".zip")) {
                readZip(raw, mediaType, result);
            } else if (lower.endsWith(".gz")) {
                try (InputStream gzip = new GZIPInputStream(raw)) {
                    result.add(name.substring(0, name.length() - ".gz".length()), mediaType, gzip.readAllBytes());
                }
            } else {
                result.add(name, mediaType, raw.readAllBytes());
            }
        } catch (IOException e) {
            throw new RdfParseException(name + ": cannot read: " + e, e);
        }
        return result.loaded();
    }

    private static void readTar(InputStream decompressed, String mediaType, Accumulator result) throws IOException {
        try (TarArchiveInputStream tar = new TarArchiveInputStream(decompressed)) {
            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                if (entry.isFile()) {
                    result.add(entry.getName(), mediaType, tar.readAllBytes());
                }
            }
        }
    }

    private static void readZip(InputStream raw, String mediaType, Accumulator result) throws IOException {
        ZipInputStream zip = new ZipInputStream(raw);
        ZipEntry entry;
        boolean any = false;
        while ((entry = zip.getNextEntry()) != null) {
            any = true;
            if (!entry.isDirectory()) {
                result.add(entry.getName(), mediaType, zip.readAllBytes());
            }
        }
        if (!any) {
            throw new RdfParseException("not a zip archive, or an empty one");
        }
    }

    /** Collects the documents of one file into one dataset. */
    private static final class Accumulator {
        private DatasetGraph dataset;
        private long statements;

        void add(String documentName, String mediaType, byte[] bytes) {
            byte[] content = toUtf8(bytes, documentName);
            DatasetGraph parsed = DatasetGraphFactory.create();
            if (!isBlank(content)) {
                Lang lang = RdfFormats.forMediaType(mediaType);
                if (lang == null) {
                    lang = RdfFormats.forFileName(documentName);
                }
                if (lang == null) {
                    throw new RdfParseException("cannot determine the RDF syntax of " + documentName
                            + (mediaType == null || mediaType.isBlank() ? "" : " (media type " + mediaType + ")"));
                }
                // the XML parser reads the byte order mark and the encoding declaration itself
                statements += parse(lang == Lang.RDFXML ? bytes : content, lang, documentName, parsed);
            }
            if (dataset == null) {
                dataset = parsed;
            } else {
                parsed.find().forEachRemaining(dataset::add);
            }
        }

        Loaded loaded() {
            DatasetGraph result = dataset == null ? DatasetGraphFactory.create() : dataset;
            return new Loaded(result, statements - Iter.count(result.find()));
        }

        private static boolean isBlank(byte[] content) {
            for (byte b : content) {
                if (!Character.isWhitespace(b)) {
                    return false;
                }
            }
            return true;
        }
    }

    /** Re-encodes a document that starts with a UTF-16 byte order mark as UTF-8; other documents are UTF-8 already. */
    private static byte[] toUtf8(byte[] content, String documentName) {
        if (content.length < 2) {
            return content;
        }
        int first = content[0] & 0xFF;
        int second = content[1] & 0xFF;
        if ((first == 0xFF && second == 0xFE) || (first == 0xFE && second == 0xFF)) {
            try {
                // the UTF-16 decoder reads the byte order from the mark and drops it
                CharBuffer text = StandardCharsets.UTF_16.newDecoder().decode(ByteBuffer.wrap(content));
                return text.toString().getBytes(StandardCharsets.UTF_8);
            } catch (CharacterCodingException e) {
                throw new RdfParseException(documentName + ": not valid UTF-16 after its byte order mark", e);
            }
        }
        return content;
    }

    /** Parses a document into the dataset and returns the number of statements read. */
    private static long parse(byte[] content, Lang lang, String documentName, DatasetGraph target) {
        try {
            return parseAs(content, lang, target);
        } catch (RuntimeException first) {
            if (lang == Lang.NTRIPLES && new String(content, StandardCharsets.UTF_8).contains("<<")) {
                // N-Triples-star files (<< s p o >>) are valid Turtle, which Jena 5 reads with that syntax.
                DatasetGraph retry = DatasetGraphFactory.create();
                try {
                    long count = parseAs(content, Lang.TURTLE, retry);
                    retry.find().forEachRemaining(target::add);
                    return count;
                } catch (RuntimeException second) {
                    // the error of the declared syntax is the informative one
                }
            }
            String detail = lang == Lang.N3 ? " (N3 is read as Turtle)" : "";
            throw new RdfParseException("cannot read " + documentName + " as " + lang.getLabel() + detail + ": "
                    + first.getMessage(), first);
        }
    }

    private static long parseAs(byte[] content, Lang lang, DatasetGraph target) {
        StreamRDFCounting sink = StreamRDFLib.count(StreamRDFLib.dataset(target));
        RDFParser.create()
                .source(new ByteArrayInputStream(content))
                .forceLang(lang)
                .base(BASE)
                .errorHandler(FAIL_ON_ERRORS)
                .parse(sink);
        return sink.count();
    }
}
