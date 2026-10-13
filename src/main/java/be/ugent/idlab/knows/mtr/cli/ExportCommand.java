package be.ugent.idlab.knows.mtr.cli;

import be.ugent.idlab.knows.mtr.report.ImplementationReport;
import be.ugent.idlab.knows.mtr.run.ReportFiles;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** {@code mtr export}: writes the CSV of the RML implementation report. */
@Command(name = "export", mixinStandardHelpOptions = true,
        description = "Writes the implementation-report CSV (testcase_id,status,notes) of a complete run.")
public final class ExportCommand implements Callable<Integer> {
    @Spec
    private CommandSpec spec;

    @Parameters(index = "0", paramLabel = "<report.json>", description = "The report of a complete run.")
    private Path report;

    @Override
    public Integer call() {
        var out = spec.commandLine().getOut();
        out.print(ImplementationReport.export(ReportFiles.read(report)));
        out.flush();
        return 0;
    }
}
