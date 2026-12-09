package be.ugent.idlab.knows.mtr.corpus;

import be.ugent.idlab.knows.mtr.MtrException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * A corpus: a folder of case folders with a {@code metadata.csv}, combined with an overlay.
 *
 * @param name         the corpus name
 * @param dir          the folder holding the cases and {@code metadata.csv}
 * @param source       where the corpus comes from, or null
 * @param reportModule the name in the implementation report's module list, or null when the corpus is not reported
 * @param cases        the cases in metadata order
 */
public record Corpus(String name, Path dir, Source source, String reportModule, List<Case> cases) {

    /**
     * Loads a corpus from a folder.
     *
     * @param dir     the folder holding the case folders and {@code metadata.csv}
     * @param overlay the overlay file, or null for none
     * @return the corpus
     */
    public static Corpus load(Path dir, Path overlay) {
        Path folder = dir.toAbsolutePath().normalize();
        Path metadata = folder.resolve("metadata.csv");
        if (!Files.isRegularFile(metadata)) {
            throw new MtrException(folder + " has no metadata.csv");
        }
        Overlay config = overlay == null ? Overlay.none(String.valueOf(folder.getFileName()))
                : OverlayReader.read(overlay);
        Map<String, MetadataReader.Row> rows = MetadataReader.read(metadata);
        for (String id : config.cases().keySet()) {
            if (!rows.containsKey(id)) {
                throw new MtrException("overlay " + config.name() + ": case " + id + " is not in " + metadata);
            }
        }
        List<Case> cases = new ArrayList<>();
        for (MetadataReader.Row row : rows.values()) {
            cases.add(buildCase(row, config.cases().get(row.id()), config.baseIri(), folder.resolve(row.id())));
        }
        return new Corpus(config.name(), folder, config.source(), config.reportModule(), List.copyOf(cases));
    }

    private static Case buildCase(MetadataReader.Row row, CaseOverlay overlay, String defaultBaseIri, Path caseDir) {
        Adaptation adaptation = overlay == null ? null : overlay.adaptation();
        boolean error = adaptation != null && adaptation.error() != null ? adaptation.error() : row.error();
        List<ExpectedOutput> outputs = row.outputs();
        if (adaptation != null && adaptation.outputs() != null) {
            outputs = adaptation.outputs().stream().map(file -> ExpectedOutput.of(file, null)).toList();
        }
        Set<String> requires = new TreeSet<>(requirements(caseDir, row.mapping(), adaptation));
        if (overlay != null) {
            requires.addAll(overlay.requires());
        }
        String expectedError = overlay == null ? null : overlay.expectedError();
        if (expectedError != null && !error) {
            throw new MtrException("case " + row.id() + ": 'expected-error' on a case that expects no error");
        }
        return new Case(row.id(), row.title(), row.description(),
                row.specification() == null ? "" : row.specification(),
                row.baseIri() != null ? row.baseIri() : defaultBaseIri, row.mapping(), row.inputs(), outputs,
                row.outputs().stream().map(ExpectedOutput::file).toList(), error, List.copyOf(requires),
                overlay == null ? null : overlay.deferred(), adaptation, overlay == null ? null : overlay.stream(),
                expectedError, caseDir);
    }

    /** Derives the requirements from the mapping, as the adaptation leaves it; a missing mapping needs nothing. */
    private static Set<String> requirements(Path caseDir, String mapping, Adaptation adaptation) {
        Path file = caseDir.resolve(mapping);
        if (adaptation != null && adaptation.files() != null && Files.isRegularFile(adaptation.files().resolve(mapping))) {
            file = adaptation.files().resolve(mapping);
        }
        if (!Files.isRegularFile(file)) {
            return Set.of();
        }
        try {
            return Requirements.derive(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new MtrException("cannot read " + file + ": " + e.getMessage(), e);
        }
    }

    /**
     * Selects cases from several corpora by glob patterns on their ids ({@code *} and {@code ?}).
     *
     * @param corpora  the corpora
     * @param patterns the patterns; none selects every case
     * @return the matching cases of each corpus, in corpus order
     * @throws MtrException when a pattern matches no case of any corpus
     */
    public static Map<Corpus, List<Case>> select(List<Corpus> corpora, List<String> patterns) {
        List<Pattern> compiled = patterns.stream().map(Corpus::glob).toList();
        for (int i = 0; i < compiled.size(); i++) {
            Pattern pattern = compiled.get(i);
            if (corpora.stream().flatMap(c -> c.cases().stream()).noneMatch(c -> pattern.matcher(c.id()).matches())) {
                throw new MtrException("no case in " + String.join(", ", corpora.stream().map(Corpus::name).toList())
                        + " matches '" + patterns.get(i) + "'");
            }
        }
        Map<Corpus, List<Case>> selected = new LinkedHashMap<>();
        for (Corpus corpus : corpora) {
            selected.put(corpus, compiled.isEmpty() ? corpus.cases() : corpus.cases().stream()
                    .filter(c -> compiled.stream().anyMatch(p -> p.matcher(c.id()).matches())).toList());
        }
        return selected;
    }

    private static Pattern glob(String glob) {
        StringBuilder regex = new StringBuilder();
        for (char c : glob.toCharArray()) {
            switch (c) {
                case '*' -> regex.append(".*");
                case '?' -> regex.append('.');
                default -> regex.append(Pattern.quote(String.valueOf(c)));
            }
        }
        return Pattern.compile(regex.toString());
    }

    /**
     * Checks that the folder and the mapping of each selected case exist.
     *
     * @param selected the cases about to run
     * @throws MtrException when a case folder or mapping is missing
     */
    public void check(List<Case> selected) {
        for (Case c : selected) {
            if (!Files.isDirectory(c.dir())) {
                throw new MtrException("case " + c.id() + ": folder " + c.dir() + " does not exist");
            }
            Path adapted = c.adaptationFiles();
            if (!Files.isRegularFile(c.dir().resolve(c.mapping()))
                    && (adapted == null || !Files.isRegularFile(adapted.resolve(c.mapping())))) {
                throw new MtrException("case " + c.id() + ": mapping " + c.mapping() + " does not exist");
            }
        }
    }
}
