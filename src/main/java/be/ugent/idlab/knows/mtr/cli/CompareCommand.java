package be.ugent.idlab.knows.mtr.cli;

import be.ugent.idlab.knows.mtr.report.ReportDiff;
import be.ugent.idlab.knows.mtr.run.ReportFiles;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** {@code mtr compare}: checks that two reports, such as two variants of an engine, have identical outcomes. */
@Command(name = "compare", mixinStandardHelpOptions = true,
        description = "Checks that two reports have the same outcome on every case."
                + " Exit status 0: identical, 1: different.")
public final class CompareCommand implements Callable<Integer> {
    @Spec
    private CommandSpec spec;

    @Parameters(index = "0", paramLabel = "<a.json>", description = "The first report.")
    private Path first;

    @Parameters(index = "1", paramLabel = "<b.json>", description = "The second report.")
    private Path second;

    @Override
    public Integer call() {
        var out = spec.commandLine().getOut();
        var a = ReportFiles.read(first);
        var b = ReportFiles.read(second);
        List<ReportDiff.Change> changes = ReportDiff.changes(a, b);
        if (changes.isEmpty()) {
            out.println("identical outcomes on " + a.cases().size() + " cases");
            return 0;
        }
        out.println(changes.size() + " cases differ:");
        for (ReportDiff.Change change : changes) {
            out.println("  " + change.id() + ": " + (change.before() == null ? "-" : change.before().value())
                    + " -> " + (change.after() == null ? "-" : change.after().value()));
        }
        return 1;
    }
}
