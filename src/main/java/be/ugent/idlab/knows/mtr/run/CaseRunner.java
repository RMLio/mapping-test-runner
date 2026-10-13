package be.ugent.idlab.knows.mtr.run;

import be.ugent.idlab.knows.mtr.MtrException;
import be.ugent.idlab.knows.mtr.compare.Comparison;
import be.ugent.idlab.knows.mtr.compare.DatasetComparator;
import be.ugent.idlab.knows.mtr.compare.RdfFiles;
import be.ugent.idlab.knows.mtr.compare.RdfParseException;
import be.ugent.idlab.knows.mtr.corpus.Case;
import be.ugent.idlab.knows.mtr.corpus.ExpectedOutput;
import be.ugent.idlab.knows.mtr.engine.EngineAdapter;
import be.ugent.idlab.knows.mtr.engine.RunRequest;
import be.ugent.idlab.knows.mtr.engine.RunResult;
import be.ugent.idlab.knows.mtr.service.ServiceException;
import be.ugent.idlab.knows.mtr.service.Services;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Runs cases against an engine and judges the outcome. Each case gets a folder {@code <runDir>/<id>} with its working
 * copy ({@code work}), the default output ({@code out}) and the engine's console output. The services a case requires
 * are reserved while the engine runs.
 */
public final class CaseRunner {
    private static final int MAX_EXTRA_FILES = 50;

    private final EngineAdapter engine;
    private final Path runDir;
    private final Duration timeout;
    private final String variant;
    private final Expectations expectations;
    private final Services services;

    /**
     * Creates a runner.
     *
     * @param engine       the engine to run
     * @param runDir       the folder for the working copies and outputs of the cases
     * @param timeout      the time the engine gets per case
     * @param variant      the engine variant, or null
     * @param expectations the engine's known failures
     * @param services     the services that cases can require
     */
    public CaseRunner(EngineAdapter engine, Path runDir, Duration timeout, String variant,
            Expectations expectations, Services services) {
        this.engine = engine;
        this.runDir = runDir.toAbsolutePath();
        this.timeout = timeout;
        this.variant = variant;
        this.expectations = expectations;
        this.services = services;
    }

    /**
     * Runs one case.
     *
     * @param corpus the name of the corpus the case belongs to
     * @param c      the case
     * @return the result
     * @throws MtrException when the case cannot be set up or read, which is an infrastructure problem
     */
    public CaseResult run(String corpus, Case c) {
        Expectation expectation = expectations.of(c.id());
        if (expectation.status() == Expectation.Status.INAPPLICABLE) {
            return CaseResult.of(corpus, c, expectation, Outcome.INAPPLICABLE).withMessage("inapplicable");
        }
        CaseResult base = CaseResult.of(corpus, c, expectation, Outcome.SKIPPED);
        if (c.deferred() != null) {
            return base.withMessage("deferred: " + c.deferred());
        }
        String unavailable = services.unavailable(c.requires());
        if (unavailable != null) {
            return base.withMessage("requirement unavailable: " + unavailable);
        }
        if (c.stream() != null) {
            return base.withMessage("requirement unavailable: stream harness");
        }
        try {
            return execute(corpus, c, expectation);
        } catch (IOException e) {
            throw new MtrException("case " + c.id() + ": " + e.getMessage(), e);
        }
    }

    private CaseResult execute(String corpus, Case c, Expectation expectation) throws IOException {
        Path caseRun = runDir.resolve(c.id());
        deleteRecursively(caseRun);
        Path work = caseRun.resolve("work");
        Path out = caseRun.resolve("out");
        Files.createDirectories(work);
        Files.createDirectories(out);
        Set<String> withheld = c.withheldFiles();
        copyTree(c.dir(), work, withheld);
        if (c.adaptationFiles() != null) {
            copyTree(c.adaptationFiles(), work, withheld);
        }
        Set<String> initial = filesUnder(work);

        ExpectedOutput defaultOutput = c.defaultOutput();
        boolean ntriples = defaultOutput != null && (defaultOutput.file().endsWith(".nt")
                || "application/n-triples".equals(defaultOutput.mediaType()));
        Path outputFile = out.resolve(ntriples ? "default.nt" : "default.nq");
        RunRequest request = new RunRequest(work, work.resolve(c.mapping()), c.baseIri(), outputFile,
                ntriples ? "ntriples" : "nquads", timeout, variant, caseRun);

        RunResult result;
        long durationMs;
        try (Services.Lease lease = services.open(c.requires(), work)) {
            substitute(request.mapping(), lease.placeholders());
            long start = System.nanoTime();
            result = engine.run(request);
            durationMs = Duration.ofNanos(System.nanoTime() - start).toMillis();
        } catch (ServiceException e) {
            return CaseResult.of(corpus, c, expectation, Outcome.FAILED).withMessage(e.getMessage());
        }

        CaseResult judged = switch (result.kind()) {
            case TIMEOUT -> CaseResult.of(corpus, c, expectation, Outcome.TIMEOUT).withMessage(result.message());
            case FAILED -> c.errorExpected()
                    ? CaseResult.of(corpus, c, expectation, Outcome.PASSED).withMessage(result.message())
                    : CaseResult.of(corpus, c, expectation, Outcome.ERROR).withMessage(result.message());
            case COMPLETED -> c.errorExpected()
                    ? CaseResult.of(corpus, c, expectation, Outcome.NO_ERROR)
                            .withMessage("the engine completed on a case that expects an error")
                    : judgeOutput(corpus, c, expectation, work, outputFile, caseRun);
        };
        List<String> extra = extraFiles(work, initial, withheld);
        if (extra.size() > MAX_EXTRA_FILES) {
            extra = Stream.concat(extra.stream().limit(MAX_EXTRA_FILES), Stream.of("...")).toList();
        }
        return judged.withDetails(durationMs, judged.message(), judged.duplicates(), judged.diff(), extra);
    }

    private CaseResult judgeOutput(String corpus, Case c, Expectation expectation, Path work, Path outputFile,
            Path caseRun) throws IOException {
        List<String> incomplete = Stream.concat(incompleteParts(Objects.requireNonNull(outputFile.getParent())).stream(),
                incompleteParts(work).stream()).toList();
        if (!incomplete.isEmpty()) {
            return CaseResult.of(corpus, c, expectation, Outcome.ERROR)
                    .withMessage("incomplete part file left by the engine: " + incomplete.get(0));
        }
        if (c.expectedOutputs().isEmpty()) {
            return CaseResult.of(corpus, c, expectation, Outcome.FAILED)
                    .withMessage("the case names no expected output; fix it with an adaptation");
        }

        List<String> problems = new ArrayList<>();
        StringBuilder diffs = new StringBuilder();
        long duplicates = 0;
        for (ExpectedOutput output : c.expectedOutputs()) {
            Path expectedFile = c.expectedFile(output);
            if (!Files.isRegularFile(expectedFile)) {
                problems.add("expected output " + output.file() + " does not exist");
                continue;
            }
            RdfFiles.Loaded expected;
            try {
                expected = RdfFiles.load(expectedFile, output.mediaType());
            } catch (RdfParseException e) {
                problems.add("cannot read expected output " + output.file() + ": " + e.getMessage());
                continue;
            }
            Path actualFile = output.defaultOutput() ? collectDefault(outputFile, caseRun) : work.resolve(output.file());
            RdfFiles.Loaded actual;
            try {
                actual = Files.isRegularFile(actualFile)
                        ? RdfFiles.load(actualFile, output.defaultOutput() ? null : output.mediaType())
                        : RdfFiles.empty();
            } catch (RdfParseException e) {
                problems.add("cannot read output " + output.file() + ": " + e.getMessage());
                continue;
            }
            duplicates += actual.duplicates();
            Comparison comparison = DatasetComparator.compare(expected.dataset(), actual.dataset());
            if (!comparison.equal()) {
                problems.add("output " + output.file() + " differs from the expected output");
                diffs.append(output.file()).append(":\n").append(comparison.diff()).append('\n');
            }
        }
        Outcome outcome = problems.isEmpty() ? Outcome.PASSED : Outcome.FAILED;
        return CaseResult.of(corpus, c, expectation, outcome)
                .withDetails(0, String.join("; ", problems), duplicates, diffs.toString().stripTrailing(), List.of());
    }

    /** Replaces the placeholders of the services in the working copy of the mapping, the longest name first. */
    private static void substitute(Path mapping, Map<String, String> placeholders) throws IOException {
        if (placeholders.isEmpty() || !Files.isRegularFile(mapping)) {
            return;
        }
        String text = Files.readString(mapping, StandardCharsets.UTF_8);
        String replaced = text;
        for (String name : placeholders.keySet().stream()
                .sorted(Comparator.comparing(String::length).reversed()).toList()) {
            replaced = replaced.replace(name, placeholders.get(name));
        }
        if (!replaced.equals(text)) {
            Files.writeString(mapping, replaced, StandardCharsets.UTF_8);
        }
    }

    /** Returns the default output as one file: the file itself, or the concatenation of the files of a folder. */
    private static Path collectDefault(Path outputFile, Path caseRun) throws IOException {
        if (!Files.isDirectory(outputFile)) {
            return outputFile;
        }
        Path collected = caseRun.resolve("collected-" + outputFile.getFileName());
        List<Path> parts;
        try (Stream<Path> walk = Files.walk(outputFile)) {
            parts = walk.filter(Files::isRegularFile).filter(p -> !isMarker(outputFile, p)).sorted(Comparator.comparing(p -> relative(outputFile, p)))
                    .toList();
        }
        try (OutputStream out = Files.newOutputStream(collected)) {
            for (Path part : parts) {
                byte[] bytes = Files.readAllBytes(part);
                out.write(bytes);
                if (bytes.length > 0 && bytes[bytes.length - 1] != '\n') {
                    out.write('\n');
                }
            }
        }
        return collected;
    }

    /** Returns whether a file is a hidden or marker file (such as _SUCCESS or .part-0.crc), which holds no output. */
    private static boolean isMarker(Path root, Path file) {
        for (Path segment : root.relativize(file)) {
            String name = segment.toString();
            if (name.startsWith(".") || name.startsWith("_")) {
                return true;
            }
        }
        return false;
    }

    private static List<String> incompleteParts(Path root) throws IOException {
        if (!Files.exists(root)) {
            return List.of();
        }
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile).filter(p -> {
                String name = String.valueOf(p.getFileName());
                return name.contains(".inprogress") || name.endsWith(".pending");
            }).map(p -> relative(root, p)).sorted().toList();
        }
    }

    private static List<String> extraFiles(Path work, Set<String> initial, Set<String> withheld) throws IOException {
        Set<String> extra = new TreeSet<>(filesUnder(work));
        extra.removeAll(initial);
        extra.removeAll(withheld);
        return List.copyOf(extra);
    }

    private static Set<String> filesUnder(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return new TreeSet<>(walk.filter(Files::isRegularFile).map(p -> relative(root, p)).toList());
        }
    }

    private static String relative(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    private static void copyTree(Path from, Path to, Set<String> exclude) throws IOException {
        Files.walkFileTree(from, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Files.createDirectories(to.resolve(from.relativize(dir).toString()));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (!exclude.contains(relative(from, file))) {
                    Files.copy(file, to.resolve(from.relativize(file).toString()),
                            StandardCopyOption.REPLACE_EXISTING);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void deleteRecursively(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
