package be.ugent.idlab.knows.mtr.compare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream;
import org.apache.jena.atlas.iterator.Iter;
import org.apache.jena.sparql.core.DatasetGraph;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RdfFilesTest {
    private static final String NQUADS = "<http://example.com/s> <http://example.com/p> \"o\" <http://example.com/g> .\n";
    private static final String TRIG = "<http://example.com/g> { <http://example.com/s> <http://example.com/p> \"o\" }\n";
    private static final String TRIPLE_NT = "<http://example.com/s> <http://example.com/p> \"o\" .\n";

    @TempDir
    Path dir;

    private Path write(String name, String content) throws IOException {
        Path file = dir.resolve(name);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    private DatasetGraph load(Path file, String mediaType) throws IOException {
        return RdfFiles.load(file, mediaType).dataset();
    }

    private void assertSameAs(String expectedNQuads, Path file, String mediaType) throws IOException {
        Path expected = write("expected-" + file.getFileName() + ".nq", expectedNQuads);
        Comparison comparison = DatasetComparator.compare(load(expected, null), load(file, mediaType));
        assertTrue(comparison.equal(), comparison.diff());
    }

    @Test
    void readsEverySyntaxByExtension() throws IOException {
        assertSameAs(NQUADS, write("a.nq", NQUADS), null);
        assertSameAs(TRIPLE_NT, write("a.nt", TRIPLE_NT), null);
        assertSameAs(TRIPLE_NT, write("a.ttl", "<http://example.com/s> <http://example.com/p> \"o\" .\n"), null);
        assertSameAs(NQUADS, write("a.trig", TRIG), null);
        assertSameAs(TRIPLE_NT, write("a.jsonld", """
                {"@id": "http://example.com/s", "http://example.com/p": "o"}
                """), null);
        assertSameAs(TRIPLE_NT, write("a.rdfxml", """
                <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#" xmlns:ex="http://example.com/">
                  <rdf:Description rdf:about="http://example.com/s"><ex:p>o</ex:p></rdf:Description>
                </rdf:RDF>
                """), null);
        assertSameAs(TRIPLE_NT, write("a.rdfjson", """
                {"http://example.com/s": {"http://example.com/p": [{"type": "literal", "value": "o"}]}}
                """), null);
        assertSameAs(TRIPLE_NT, write("a.n3", "@prefix ex: <http://example.com/> .\nex:s ex:p \"o\" .\n"), null);
    }

    @Test
    void theMediaTypeWinsOverTheExtension() throws IOException {
        assertSameAs(NQUADS, write("output.dat", NQUADS), "application/n-quads");
        assertSameAs(TRIPLE_NT, write("dump.txt", "@prefix ex: <http://example.com/> .\nex:s ex:p \"o\" .\n"),
                "text/turtle; charset=utf-8");
    }

    @Test
    void anUnknownMediaTypeFallsBackToTheExtension() throws IOException {
        assertSameAs(NQUADS, write("output.nq", NQUADS), "text.csv");
    }

    @Test
    void aUtf16FileIsReadByItsByteOrderMark() throws IOException {
        String text = "<http://example.com/s> <http://example.com/p> \"Zoë\" .\n";
        Path little = dir.resolve("le.nq");
        Files.write(little, ("﻿" + text).getBytes(StandardCharsets.UTF_16LE));
        Path big = dir.resolve("be.nq");
        Files.write(big, text.getBytes(StandardCharsets.UTF_16)); // big endian, with a byte order mark
        assertSameAs(text, little, null);
        assertSameAs(text, big, null);
        Path xml = dir.resolve("a.rdfxml");
        Files.write(xml, ("<?xml version=\"1.0\" encoding=\"UTF-16\"?>\n<rdf:RDF xmlns:rdf=\""
                + "http://www.w3.org/1999/02/22-rdf-syntax-ns#\"><rdf:Description rdf:about=\"http://example.com/s\">"
                + "<p xmlns=\"http://example.com/\">Zoë</p></rdf:Description></rdf:RDF>\n")
                .getBytes(StandardCharsets.UTF_16));
        assertSameAs(text, xml, null);
        Path broken = dir.resolve("broken.nq");
        Files.write(broken, new byte[] {(byte) 0xFF, (byte) 0xFE, 0x00, (byte) 0xD8, 0x3C});
        RdfParseException e = assertThrows(RdfParseException.class, () -> RdfFiles.load(broken, null));
        assertTrue(e.getMessage().contains("not valid UTF-16"), e.getMessage());
    }

    @Test
    void anUnknownSyntaxIsAnError() throws IOException {
        Path file = write("output.dat", NQUADS);
        RdfParseException e = assertThrows(RdfParseException.class, () -> RdfFiles.load(file, null));
        assertTrue(e.getMessage().contains("cannot determine the RDF syntax of output.dat"), e.getMessage());
    }

    @Test
    void aSyntaxErrorIsAnError() throws IOException {
        Path file = write("broken.nq", "<http://a> <http://p> .\n");
        RdfParseException e = assertThrows(RdfParseException.class, () -> RdfFiles.load(file, null));
        assertTrue(e.getMessage().contains("cannot read broken.nq as N-Quads"), e.getMessage());
    }

    @Test
    void valuesAreNotCanonicalised() throws IOException {
        DatasetGraph dataset = load(write("v.nq",
                "<http://a> <http://p> \"01\"^^<http://www.w3.org/2001/XMLSchema#integer> .\n"), null);
        assertEquals("01", Iter.first(dataset.find()).getObject().getLiteralLexicalForm());
    }

    @Test
    void n3IsReadAsTurtle() throws IOException {
        Path file = write("formula.n3", "@prefix ex: <http://example.com/> .\nex:s ex:p { ex:a ex:b ex:c } .\n");
        RdfParseException e = assertThrows(RdfParseException.class, () -> RdfFiles.load(file, null));
        assertTrue(e.getMessage().contains("N3 is read as Turtle"), e.getMessage());
    }

    @Test
    void anEmptyFileIsAnEmptyDatasetInEverySyntax() throws IOException {
        for (String name : new String[] {"e.nq", "e.ttl", "e.jsonld", "e.rdfxml", "e.rdfjson"}) {
            assertTrue(load(write(name, "  \n"), null).isEmpty(), name);
        }
    }

    @Test
    void ntriplesStarFilesAreReadThroughTurtle() throws IOException {
        Path file = write("star.nt", """
                _:b0 <http://example/p> <http://example/o> .
                << _:b0 <http://example/p> <http://example/o> >> <http://example/q> "ABC" .
                """);
        Path same = write("same.nt", """
                _:x <http://example/p> <http://example/o> .
                << _:x <http://example/p> <http://example/o> >> <http://example/q> "ABC" .
                """);
        Path other = write("other.nt", """
                _:x <http://example/p> <http://example/o> .
                << _:y <http://example/p> <http://example/o> >> <http://example/q> "ABC" .
                """);
        assertTrue(DatasetComparator.compare(load(file, null), load(same, null)).equal());
        assertTrue(!DatasetComparator.compare(load(file, null), load(other, null)).equal());
    }

    @Test
    void aTurtleFileNamedNtIsNotRetriedAsTurtle() throws IOException {
        Path file = write("turtle.nt", "@prefix ex: <http://example.com/> .\nex:s ex:p \"o\" .\n");
        RdfParseException e = assertThrows(RdfParseException.class, () -> RdfFiles.load(file, null));
        assertTrue(e.getMessage().contains("N-Triples"), e.getMessage());
    }

    @Test
    void corruptArchivesAreParseErrors() throws IOException {
        byte[] tar = tarOf("a.nq", NQUADS);
        Path truncatedGz = dir.resolve("truncated.tar.gz");
        ByteArrayOutputStream gz = new ByteArrayOutputStream();
        try (OutputStream out = new GZIPOutputStream(gz)) {
            out.write(tar);
        }
        Files.write(truncatedGz, java.util.Arrays.copyOf(gz.toByteArray(), gz.size() / 2));
        Path badXz = write("bad.tar.xz", "this is not xz");
        Path badZip = write("bad.zip", "this is not a zip");
        Path badTar = write("bad.tar.gz", "this is not gzip");
        for (Path file : new Path[] {truncatedGz, badXz, badZip, badTar}) {
            assertThrows(RdfParseException.class, () -> RdfFiles.load(file, null), file.toString());
        }
    }

    @Test
    void readsGzip() throws IOException {
        Path file = dir.resolve("a.nq.gz");
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(file))) {
            out.write(NQUADS.getBytes(StandardCharsets.UTF_8));
        }
        assertSameAs(NQUADS, file, null);
    }

    @Test
    void readsZip() throws IOException {
        Path file = dir.resolve("a.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("dir/"));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("dir/a.nq"));
            zip.write(NQUADS.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertSameAs(NQUADS, file, null);
    }

    @Test
    void readsTarGzAndTarXz() throws IOException {
        byte[] tar = tarOf("a.nq", NQUADS);
        Path gz = dir.resolve("a.tar.gz");
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(gz))) {
            out.write(tar);
        }
        assertSameAs(NQUADS, gz, null);
        Path xz = dir.resolve("a.tar.xz");
        try (OutputStream out = new XZCompressorOutputStream(Files.newOutputStream(xz))) {
            out.write(tar);
        }
        assertSameAs(NQUADS, xz, null);
    }

    @Test
    void anArchiveWithSeveralDocumentsIsTheirUnionWithSeparateBlankNodes() throws IOException {
        Path file = dir.resolve("two.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            for (String name : new String[] {"1.nq", "2.nq"}) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write("_:b <http://p> \"1\" .\n".getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        assertEquals(2, Iter.count(load(file, null).find()));
    }

    @Test
    void aDamagedArchiveIsAnError() throws IOException {
        Path file = write("broken.nq.gz", "not gzip");
        assertThrows(RdfParseException.class, () -> RdfFiles.load(file, null));
    }

    private static byte[] tarOf(String name, String content) throws IOException {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(buffer)) {
            TarArchiveEntry entry = new TarArchiveEntry(name);
            entry.setSize(bytes.length);
            tar.putArchiveEntry(entry);
            tar.write(bytes);
            tar.closeArchiveEntry();
        }
        return buffer.toByteArray();
    }
}
