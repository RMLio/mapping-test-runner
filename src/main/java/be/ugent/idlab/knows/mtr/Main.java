package be.ugent.idlab.knows.mtr;

import be.ugent.idlab.knows.mtr.cli.CompareCommand;
import be.ugent.idlab.knows.mtr.cli.CompareOutputCommand;
import be.ugent.idlab.knows.mtr.cli.DiffCommand;
import be.ugent.idlab.knows.mtr.cli.ExportCommand;
import be.ugent.idlab.knows.mtr.cli.FetchCommand;
import be.ugent.idlab.knows.mtr.cli.ReportCommand;
import be.ugent.idlab.knows.mtr.cli.RunCommand;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;

/** The {@code mtr} command line: a conformance test runner for RML mapping engines. */
@Command(name = "mtr", mixinStandardHelpOptions = true, versionProvider = Main.VersionProvider.class,
        description = "Runs RML mapping engines on conformance cases and judges their output as RDF datasets.",
        subcommands = {FetchCommand.class, RunCommand.class, ReportCommand.class, DiffCommand.class,
            CompareCommand.class, CompareOutputCommand.class, ExportCommand.class})
public final class Main implements Runnable {
    /** The exit status of a usage or infrastructure error. */
    public static final int EXIT_ERROR = 2;

    @Spec
    private CommandSpec spec;

    /** Provides the runner version to picocli. */
    static final class VersionProvider implements CommandLine.IVersionProvider {
        @Override
        public String[] getVersion() {
            return new String[] {"mtr " + Version.get()};
        }
    }

    @Override
    public void run() {
        spec.commandLine().usage(spec.commandLine().getOut());
    }

    /**
     * Runs the command line.
     *
     * @param args the arguments
     */
    public static void main(String[] args) {
        System.exit(execute(new PrintWriter(System.out, true, StandardCharsets.UTF_8),
                new PrintWriter(System.err, true, StandardCharsets.UTF_8), args));
    }

    /**
     * Runs the command line with the given output streams.
     *
     * @param out  where normal output goes
     * @param err  where messages and errors go
     * @param args the arguments
     * @return the exit status: 0 and 1 are decided by the command, 2 means a usage or infrastructure error
     */
    public static int execute(PrintWriter out, PrintWriter err, String... args) {
        CommandLine commandLine = new CommandLine(new Main());
        commandLine.setOut(out);
        commandLine.setErr(err);
        commandLine.setExecutionExceptionHandler((exception, cmd, parseResult) -> {
            if (exception instanceof MtrException) {
                cmd.getErr().println("mtr: " + exception.getMessage());
            } else {
                exception.printStackTrace(cmd.getErr());
            }
            return EXIT_ERROR;
        });
        int status = commandLine.execute(args);
        out.flush();
        err.flush();
        return status;
    }
}
