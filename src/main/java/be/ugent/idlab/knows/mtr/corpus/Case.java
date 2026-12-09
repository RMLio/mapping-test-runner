package be.ugent.idlab.knows.mtr.corpus;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * One conformance case: a folder with a mapping, inputs and expected outputs, as described by {@code metadata.csv}
 * and the overlay.
 *
 * @param id              the case id, also its folder name
 * @param title           the title
 * @param description     the description
 * @param specification   the specification module the case belongs to
 * @param baseIri         the base IRI to run the mapping with
 * @param mapping         the mapping file, relative to the case folder
 * @param inputs          the input files
 * @param expectedOutputs the outputs a correct engine writes (after adaptation)
 * @param upstreamOutputs the output files that upstream's metadata names, which are never copied into a working copy
 * @param errorExpected   whether a correct engine reports an error (after adaptation)
 * @param requires        the services the case needs
 * @param deferred        the reason the case is skipped in every run, or null
 * @param adaptation      the adaptation of the case, or null
 * @param stream          the feed of a stream case, or null
 * @param expectedError   the IRI of the RER error class a correct engine reports, or null
 * @param dir             the case folder
 */
public record Case(String id, String title, String description, String specification, String baseIri, String mapping,
        List<CaseInput> inputs, List<ExpectedOutput> expectedOutputs, List<String> upstreamOutputs,
        boolean errorExpected, List<String> requires, String deferred, Adaptation adaptation, StreamFeed stream,
        String expectedError, Path dir) {

    /** Keeps immutable copies of the lists. */
    public Case {
        inputs = List.copyOf(inputs);
        expectedOutputs = List.copyOf(expectedOutputs);
        upstreamOutputs = List.copyOf(upstreamOutputs);
        requires = List.copyOf(requires);
    }

    /** Returns whether an adaptation changes this case. */
    public boolean adapted() {
        return adaptation != null;
    }

    /** Returns the files that must not be present in a working copy: every output upstream or the adaptation names. */
    public Set<String> withheldFiles() {
        Set<String> files = new LinkedHashSet<>(upstreamOutputs);
        expectedOutputs.forEach(o -> files.add(o.file()));
        return files;
    }

    /** Returns the expected default output, or null when the case has none. */
    public ExpectedOutput defaultOutput() {
        return expectedOutputs.stream().filter(ExpectedOutput::defaultOutput).findFirst().orElse(null);
    }

    /** Returns the folder of the adaptation files, or null. */
    public Path adaptationFiles() {
        return adaptation == null ? null : adaptation.files();
    }

    /** Returns where an expected output file is stored: in the adaptation files when they replace it, else in the case folder. */
    public Path expectedFile(ExpectedOutput output) {
        Path adapted = adaptationFiles();
        if (adapted != null && Files.isRegularFile(adapted.resolve(output.file()))) {
            return adapted.resolve(output.file());
        }
        return dir.resolve(output.file());
    }
}
