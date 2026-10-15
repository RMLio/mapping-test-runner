package be.ugent.idlab.knows.mtr.corpus;

import be.ugent.idlab.knows.mtr.MtrException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.FileSystemAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;

/**
 * The corpora that the runner knows by name, each an overlay in the jar ({@code corpora/<name>.yaml}). The cases are
 * fetched into a cache folder from the commit that the overlay's {@code source} pins, or, without a source, are in the
 * jar ({@code corpora/<name>/}).
 */
public final class Corpora {
    /** The environment variable that sets the cache folder. */
    public static final String CACHE_VARIABLE = "MTR_CACHE";

    private static final Pattern COMMIT = Pattern.compile("[0-9a-f]{40}");
    private static final Pattern REPOSITORY = Pattern.compile("https?://[^/]+/(?:.*/)?([A-Za-z0-9_.-]+)");
    private static final Duration TIMEOUT = Duration.ofMinutes(5);
    private static final int RENAME_ATTEMPTS = 10;
    private static final Duration RENAME_WAIT = Duration.ofMillis(100);

    private Corpora() {
    }

    /** Returns the cache folder: {@code $MTR_CACHE}, else {@code ~/.cache/mapping-test-runner}. */
    public static Path defaultCache() {
        String configured = System.getenv(CACHE_VARIABLE);
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured);
        }
        return Path.of(System.getProperty("user.home"), ".cache", "mapping-test-runner");
    }

    /** Returns the names of the built-in corpora, sorted. */
    public static List<String> names() {
        try (Stream<Path> files = Files.list(builtIn())) {
            return files.map(p -> String.valueOf(p.getFileName())).filter(n -> n.endsWith(".yaml"))
                    .map(n -> n.substring(0, n.length() - ".yaml".length())).sorted().toList();
        } catch (IOException e) {
            throw new MtrException("cannot list the built-in corpora: " + e.getMessage(), e);
        }
    }

    /** Returns whether a name is a built-in corpus. */
    public static boolean isBuiltIn(String name) {
        return names().contains(name);
    }

    /** Returns the overlay file of a built-in corpus. */
    public static Path overlay(String name) {
        if (!isBuiltIn(name)) {
            throw new MtrException("unknown corpus '" + name + "' (known: " + String.join(", ", names()) + ")");
        }
        return builtIn().resolve(name + ".yaml");
    }

    /**
     * Loads a built-in corpus from the jar or from the cache, fetching it first when it is not there.
     *
     * @param name    the corpus name
     * @param cache   the cache folder
     * @param offline whether fetching is forbidden
     * @return the corpus
     * @throws MtrException when the corpus is unknown, or missing from the cache while offline, or cannot be fetched
     */
    public static Corpus load(String name, Path cache, boolean offline) {
        Path overlay = overlay(name);
        Source source = OverlayReader.read(overlay).source();
        if (source == null) {
            return Corpus.load(builtIn().resolve(name), overlay);
        }
        Path dir = folder(name, source, cache);
        if (!Files.isDirectory(dir)) {
            if (offline) {
                throw new MtrException("corpus " + name + " is not in the cache " + cache + "; run mtr fetch first");
            }
            fetch(name, source, cache);
        }
        return Corpus.load(dir, overlay);
    }

    /**
     * Fetches a built-in corpus into the cache, unless it is there already.
     *
     * @param name  the corpus name
     * @param cache the cache folder
     * @return whether the corpus was downloaded
     */
    public static boolean fetch(String name, Path cache) {
        Source source = OverlayReader.read(overlay(name)).source();
        if (source == null || Files.isDirectory(folder(name, source, cache))) {
            return false;
        }
        fetch(name, source, cache);
        return true;
    }

    /**
     * Returns the cache folder of a corpus: {@code <cache>/<repository>@<commit>}, which holds its cases. The cache
     * path is made absolute and normalized, so {@code ..} resolves the same way on every operating system.
     */
    public static Path folder(String name, Source source, Path cache) {
        if (source == null || !COMMIT.matcher(source.commit()).matches()) {
            throw new MtrException("corpus " + name + ": the overlay pins no full commit (40 hexadecimal digits)");
        }
        return cache.toAbsolutePath().normalize().resolve(repositoryName(name, source) + "@" + source.commit());
    }

    private static String repositoryName(String name, Source source) {
        var matcher = REPOSITORY.matcher(source.repo());
        if (!matcher.matches()) {
            throw new MtrException("corpus " + name + ": the source " + source.repo()
                    + " is no repository URL (https://host/.../<repository>)");
        }
        return matcher.group(1);
    }

    /**
     * Downloads the archive of the pinned commit, {@code <repo>/archive/<commit>.tar.gz} as GitHub serves it, and
     * unpacks the cases folder ({@code source.path}) into the cache. The files go to a temporary folder first, which
     * is then renamed, so the cache never holds a partial corpus.
     *
     * @param name   the corpus name, for messages
     * @param source the pinned source
     * @param cache  the cache folder
     */
    static void fetch(String name, Source source, Path cache) {
        Path target = folder(name, source, cache);
        URI archive = URI.create(source.repo() + "/archive/" + source.commit() + ".tar.gz");
        String prefix = source.path() == null ? "" : source.path().replaceAll("^/+|/+$", "") + "/";
        Path partial = null;
        try {
            Path folder = Objects.requireNonNull(target.getParent());
            Files.createDirectories(folder);
            partial = Files.createTempDirectory(folder, target.getFileName() + ".partial-");
            try (HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                    .proxy(ProxySelector.getDefault()).connectTimeout(Duration.ofSeconds(30)).build();
                    InputStream body = send(client, archive, name)) {
                int files = unpack(body, prefix, partial);
                if (!Files.isRegularFile(partial.resolve("metadata.csv"))) {
                    throw new MtrException("cannot fetch corpus " + name + ": " + archive + " has no " + prefix
                            + "metadata.csv (" + files + " files under " + prefix + ")");
                }
            }
            rename(partial, target);
            partial = null;
        } catch (IOException | UncheckedIOException e) {
            throw new MtrException("cannot fetch corpus " + name + " from " + archive + ": " + e, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MtrException("interrupted while fetching corpus " + name, e);
        } finally {
            deleteQuietly(partial);
        }
    }

    /** Requests the archive and returns its body; a status other than 200 is an error. */
    private static InputStream send(HttpClient client, URI archive, String name)
            throws IOException, InterruptedException {
        HttpResponse<InputStream> response = client.send(HttpRequest.newBuilder(archive).timeout(TIMEOUT).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            response.body().close();
            throw new MtrException("cannot fetch corpus " + name + ": " + archive + " gave HTTP status "
                    + response.statusCode());
        }
        return response.body();
    }

    /**
     * Renames the unpacked folder to the corpus folder. Windows refuses the rename while a virus scanner still reads
     * the new files, so a refused rename is tried again for a few seconds. A corpus folder that another run created in
     * the meantime is as good.
     */
    private static void rename(Path partial, Path target) throws IOException, InterruptedException {
        for (int attempt = 1;; attempt++) {
            try {
                Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE);
                return;
            } catch (IOException e) {
                if (Files.isDirectory(target)) {
                    deleteQuietly(partial);
                    return;
                }
                if (attempt == RENAME_ATTEMPTS) {
                    throw e;
                }
                Thread.sleep(RENAME_WAIT.toMillis() * attempt);
            }
        }
    }

    /** Unpacks the regular files under a prefix of a GitHub archive, whose entries start with one top folder. */
    private static int unpack(InputStream gzip, String prefix, Path folder) throws IOException {
        Path into = folder.toAbsolutePath().normalize();
        int files = 0;
        try (TarArchiveInputStream tar = new TarArchiveInputStream(new GzipCompressorInputStream(gzip))) {
            for (TarArchiveEntry entry = tar.getNextEntry(); entry != null; entry = tar.getNextEntry()) {
                String entryName = entry.getName();
                int slash = entryName.indexOf('/');
                String inRepo = slash < 0 ? "" : entryName.substring(slash + 1);
                if (!entry.isFile() || !inRepo.startsWith(prefix) || inRepo.length() == prefix.length()) {
                    continue;
                }
                Path file = into.resolve(inRepo.substring(prefix.length())).normalize();
                if (!file.startsWith(into)) {
                    throw new IOException("the archive entry " + entryName + " points outside its folder");
                }
                Files.createDirectories(Objects.requireNonNull(file.getParent()));
                Files.copy(tar, file);
                files++;
            }
        }
        return files;
    }

    private static void deleteQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException e) {
            // a leftover partial folder is never read: its name differs from the corpus folder
        }
    }

    /** Returns the folder of the built-in overlays, inside the jar or in the class folder. */
    private static Path builtIn() {
        URL url = Corpora.class.getResource("/corpora");
        if (url == null) {
            throw new MtrException("the runner has no built-in corpora");
        }
        try {
            URI uri = url.toURI();
            if (!"jar".equals(uri.getScheme())) {
                return Path.of(uri);
            }
            try {
                FileSystems.newFileSystem(uri, Map.of());
            } catch (FileSystemAlreadyExistsException e) {
                // opened before; Path.of finds it
            }
            return Path.of(uri);
        } catch (URISyntaxException | IOException e) {
            throw new MtrException("cannot open the built-in corpora: " + e.getMessage(), e);
        }
    }
}
