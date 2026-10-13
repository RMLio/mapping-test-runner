package be.ugent.idlab.knows.mtr.cli;

import be.ugent.idlab.knows.mtr.report.ReportDiff;
import be.ugent.idlab.knows.mtr.run.ReportFiles;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** {@code mtr diff}: lists the cases whose outcome differs between two reports. */
@Command(name = "diff", mixinStandardHelpOptions = true,
        description = "Lists the cases whose outcome changed between two reports, for a merge request description.")
public final class DiffCommand implements Callable<Integer> {
    @Spec
    private CommandSpec spec;

    @Parameters(index = "0", paramLabel = "<before.json>", description = "The earlier report.")
    private Path before;

    @Parameters(index = "1", paramLabel = "<after.json>", description = "The later report.")
    private Path after;

    @Option(names = "--md", required = true, description = "Render as markdown.")
    private boolean markdown;

    @Override
    public Integer call() {
        var out = spec.commandLine().getOut();
        out.print(ReportDiff.markdown(ReportFiles.read(before), ReportFiles.read(after)));
        out.flush();
        return 0;
    }
}
