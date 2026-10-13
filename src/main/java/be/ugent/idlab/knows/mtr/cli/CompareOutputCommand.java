package be.ugent.idlab.knows.mtr.cli;

import be.ugent.idlab.knows.mtr.MtrException;
import be.ugent.idlab.knows.mtr.compare.Comparison;
import be.ugent.idlab.knows.mtr.compare.DatasetComparator;
import be.ugent.idlab.knows.mtr.compare.RdfFiles;
import be.ugent.idlab.knows.mtr.compare.RdfParseException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** {@code mtr compare-output}: compares two RDF files as datasets. */
@Command(name = "compare-output", mixinStandardHelpOptions = true,
        description = "Compares two RDF files as datasets."
                + " Exit status 0: equal, 1: different (the diff is printed), 2: error.")
public final class CompareOutputCommand implements Callable<Integer> {
    @Spec
    private CommandSpec spec;

    @Parameters(index = "0", paramLabel = "<expected>",
            description = "The expected file: N-Quads, N-Triples, Turtle, TriG, JSON-LD, RDF/XML, RDF/JSON or N3,"
                    + " optionally .gz, .zip, .tar.gz or .tar.xz.")
    private Path expected;

    @Parameters(index = "1", paramLabel = "<actual>", description = "The file to judge.")
    private Path actual;

    @Override
    public Integer call() {
        var out = spec.commandLine().getOut();
        Comparison comparison = DatasetComparator.compare(load(expected).dataset(), load(actual).dataset());
        if (comparison.equal()) {
            out.println("equal");
            return 0;
        }
        out.println("different");
        out.println(comparison.diff());
        return 1;
    }

    private static RdfFiles.Loaded load(Path file) {
        if (!Files.isRegularFile(file)) {
            throw new MtrException("not a file: " + file);
        }
        try {
            return RdfFiles.load(file, null);
        } catch (RdfParseException e) {
            throw new MtrException(file + ": " + e.getMessage(), e);
        }
    }
}
