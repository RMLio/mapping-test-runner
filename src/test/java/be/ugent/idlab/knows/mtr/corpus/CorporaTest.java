package be.ugent.idlab.knows.mtr.corpus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import be.ugent.idlab.knows.mtr.MtrException;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CorporaTest {
    private static final String COMMIT = "0123456789abcdef0123456789abcdef01234567";

    @TempDir
    Path tmp;

    HttpServer server;
    byte[] archive;
    int status = 200;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/owner/suite/archive/" + COMMIT + ".tar.gz", exchange -> {
            byte[] body = status == 200 ? archive : new byte[0];
            exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private Source source(String path) {
        return new Source("http://127.0.0.1:" + server.getAddress().getPort() + "/owner/suite", COMMIT, path);
    }

    /** A GitHub-style archive: every entry under one top folder. */
    private static byte[] tarGz(Map<String, String> files) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(new GzipCompressorOutputStream(bytes))) {
            for (Map.Entry<String, String> file : files.entrySet()) {
                byte[] content = file.getValue().getBytes(StandardCharsets.UTF_8);
                TarArchiveEntry entry = new TarArchiveEntry("suite-" + COMMIT + "/" + file.getKey());
                entry.setSize(content.length);
                tar.putArchiveEntry(entry);
                tar.write(content);
                tar.closeArchiveEntry();
            }
        }
        return bytes.toByteArray();
    }

    @Test
    void theBuiltInCorporaArePinnedToFullCommits() {
        assertEquals(List.of("rml-cc", "rml-core", "rml-fnml", "rml-io", "rml-io-registry", "rml-lv", "rml-star"),
                Corpora.names());
        for (String name : Corpora.names()) {
            Overlay overlay = OverlayReader.read(Corpora.overlay(name));
            assertEquals(name, overlay.name());
            assertNotNull(overlay.source(), name);
            assertEquals("https://github.com/kg-construct/" + name, overlay.source().repo());
            assertTrue(overlay.source().commit().matches("[0-9a-f]{40}"), name);
            assertEquals("test-cases", overlay.source().path());
            assertEquals(tmp.resolve(name + "@" + overlay.source().commit()),
                    Corpora.folder(name, overlay.source(), tmp));
            overlay.cases().forEach((id, entry) -> {
                Adaptation adaptation = entry.adaptation();
                if (adaptation == null) {
                    return;
                }
                if (adaptation.files() != null) {
                    assertTrue(Files.isDirectory(adaptation.files()), id);
                    for (String output : adaptation.outputs() == null ? List.<String>of() : adaptation.outputs()) {
                        assertTrue(Files.isRegularFile(adaptation.files().resolve(output)), id + " " + output);
                    }
                }
            });
        }
        assertThrows(MtrException.class, () -> Corpora.overlay("rml-nothing"));
    }

    @Test
    void fetchUnpacksTheCasesFolderOfThePinnedCommit() throws IOException {
        archive = tarGz(Map.of("README.md", "not a case", "test-cases/metadata.csv", "ID\n",
                "test-cases/A/mapping.ttl", "m", "test-cases/A/sub/data.csv", "d"));
        Corpora.fetch("suite", source("test-cases"), tmp.resolve("sub/../."));
        Path dir = tmp.resolve("suite@" + COMMIT);
        assertEquals("ID\n", Files.readString(dir.resolve("metadata.csv")));
        assertEquals("d", Files.readString(dir.resolve("A/sub/data.csv")));
        assertFalse(Files.exists(dir.resolve("README.md")), "only the cases folder is kept");
        try (Stream<Path> entries = Files.list(tmp)) {
            assertEquals(List.of(dir), entries.toList(), "no partial folder is left");
        }
    }

    @Test
    void aFailedFetchLeavesNothingInTheCache() throws IOException {
        archive = tarGz(Map.of("test-cases/A/mapping.ttl", "m"));
        MtrException noMetadata = assertThrows(MtrException.class, () -> Corpora.fetch("suite", source("test-cases"), tmp));
        assertTrue(noMetadata.getMessage().contains("metadata.csv"), noMetadata.getMessage());
        archive = tarGz(Map.of("test-cases/metadata.csv", "ID\n", "test-cases/../../escape.txt", "x"));
        assertThrows(MtrException.class, () -> Corpora.fetch("suite", source("test-cases"), tmp));
        status = 404;
        MtrException notFound = assertThrows(MtrException.class, () -> Corpora.fetch("suite", source("test-cases"), tmp));
        assertTrue(notFound.getMessage().contains("404"), notFound.getMessage());
        try (Stream<Path> entries = Files.list(tmp)) {
            assertEquals(List.of(), entries.toList());
        }
        assertFalse(Files.exists(tmp.resolveSibling("escape.txt")));
    }

    @Test
    void aSourceNeedsAFullCommitAndARepositoryUrl() {
        assertThrows(MtrException.class, () -> Corpora.folder("x", new Source("https://github.com/o/r", "3fc5e764", null), tmp));
        assertThrows(MtrException.class, () -> Corpora.folder("x", new Source("not a url", COMMIT, null), tmp));
        assertThrows(MtrException.class, () -> Corpora.folder("x", null, tmp));
    }
}
