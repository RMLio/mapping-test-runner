package be.ugent.idlab.knows.mtr.cli;

import be.ugent.idlab.knows.mtr.report.JUnitReport;
import be.ugent.idlab.knows.mtr.report.MarkdownReport;
import be.ugent.idlab.knows.mtr.run.ReportFiles;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import picocli.CommandLine.ArgGroup;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** {@code mtr report}: renders a report.json as markdown or as JUnit XML. */
@Command(name = "report", mixinStandardHelpOptions = true, description = "Renders a report.json.")
public final class ReportCommand implements Callable<Integer> {
    @Spec
    private CommandSpec spec;

    @Parameters(index = "0", paramLabel = "<report.json>", description = "The report of a run.")
    private Path report;

    @ArgGroup(exclusive = true, multiplicity = "1")
    private Format format;

    private static final class Format {
        @Option(names = "--md",
                description = "Markdown: passed out of total per corpus, then the cases that did not pass.")
        private boolean markdown;

        @Option(names = "--junit", description = "JUnit XML, for the test report of GitLab.")
        private boolean junit;
    }

    @Override
    public Integer call() {
        var out = spec.commandLine().getOut();
        var loaded = ReportFiles.read(report);
        out.print(format.junit ? JUnitReport.render(loaded) : MarkdownReport.render(loaded));
        out.flush();
        return 0;
    }
}
