package be.ugent.idlab.knows.mtr.cli;

import be.ugent.idlab.knows.mtr.MtrException;
import be.ugent.idlab.knows.mtr.Version;
import be.ugent.idlab.knows.mtr.corpus.Case;
import be.ugent.idlab.knows.mtr.corpus.Corpus;
import be.ugent.idlab.knows.mtr.engine.CommandAdapter;
import be.ugent.idlab.knows.mtr.run.CaseResult;
import be.ugent.idlab.knows.mtr.run.CaseRunner;
import be.ugent.idlab.knows.mtr.run.Expectations;
import be.ugent.idlab.knows.mtr.run.Outcome;
import be.ugent.idlab.knows.mtr.run.Report;
import be.ugent.idlab.knows.mtr.run.ReportFiles;
import be.ugent.idlab.knows.mtr.run.Runner;
import be.ugent.idlab.knows.mtr.run.Verdict;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/** {@code mtr run}: runs an engine on the cases of a corpus and writes a report. */
@Command(name = "run", mixinStandardHelpOptions = true,
        description = "Runs an engine on the cases of a corpus, judges the output and writes report.json."
                + " Exit status 0: every case meets its expectation, 1: a regression or an unexpected pass,"
                + " 2: a usage or infrastructure error.")
public final class RunCommand implements Callable<Integer> {
    private static final Pattern DURATION = Pattern.compile("(\\d+)(ms|s|m)?");

    @Spec
    private CommandSpec spec;

    @Option(names = "--engine", required = true, paramLabel = "<engine.yaml>",
            description = "The command adapter of the engine.")
    private Path engine;

    @Option(names = "--corpus", required = true, paramLabel = "<dir>",
            description = "A folder with the case folders and metadata.csv.")
    private Path corpus;

    @Option(names = "--overlay", paramLabel = "<file.yaml>", description = "The overlay of the corpus.")
    private Path overlay;

    @Option(names = "--case", split = ",", paramLabel = "<glob>",
            description = "Run only the cases whose id matches (* and ?); repeatable.")
    private List<String> caseFilter = new ArrayList<>();

    @Option(names = "--variant", paramLabel = "<name>", description = "The engine variant to run.")
    private String variant;

    @Option(names = "--set", paramLabel = "<name=value>",
            description = "A value for a variable of the engine file, such as jar=engine.jar; repeatable.")
    private Map<String, String> variables = new LinkedHashMap<>();

    @Option(names = "--expectations", paramLabel = "<expected-results.csv>",
            description = "The known failures of the engine; unlisted cases are expected to pass.")
    private Path expectations;

    @Option(names = "--unexpected-pass", defaultValue = "fail", paramLabel = "fail|warn",
            description = "Whether a case that passes while expected to fail fails the run (default: ${DEFAULT-VALUE}).")
    private String unexpectedPass;

    @Option(names = "--jobs", defaultValue = "1", paramLabel = "<n>",
            description = "The number of cases to run at the same time (default: ${DEFAULT-VALUE}).")
    private int jobs;

    @Option(names = "--timeout", defaultValue = "120s", paramLabel = "<duration>",
            description = "The time the engine gets per case: a number with ms, s or m (default: ${DEFAULT-VALUE}).")
    private String timeout;

    @Option(names = "--out", defaultValue = "report.json", paramLabel = "<report.json>",
            description = "Where to write the report (default: ${DEFAULT-VALUE}).")
    private Path out;

    @Option(names = "--run-dir", defaultValue = "mtr-run", paramLabel = "<dir>",
            description = "Where the cases get their working copy, output and logs (default: ${DEFAULT-VALUE}).")
    private Path runDir;

    @Override
    public Integer call() {
        PrintWriter stdout = spec.commandLine().getOut();
        PrintWriter stderr = spec.commandLine().getErr();
        boolean failOnUnexpectedPass = parseUnexpectedPass();
        Duration limit = parseDuration(timeout);
        if (jobs < 1) {
            throw new MtrException("--jobs must be at least 1");
        }

        CommandAdapter adapter = CommandAdapter.load(engine, variables);
        adapter.requireVariant(variant);
        Corpus loaded = Corpus.load(corpus, overlay);
        List<Case> selected = loaded.select(caseFilter);
        loaded.check(selected);
        Expectations known = expectations == null ? Expectations.none() : Expectations.read(expectations);
        for (String id : known.ids()) {
            if (loaded.cases().stream().noneMatch(c -> c.id().equals(id))) {
                stderr.println("warning: the expectations list " + id + ", which is not a case of " + loaded.name());
            }
        }

        AtomicInteger done = new AtomicInteger();
        Runner runner = new Runner(new CaseRunner(adapter, runDir, limit, variant, known), jobs);
        List<CaseResult> results = runner.run(loaded.name(), selected, result -> {
            synchronized (stderr) {
                stderr.println("[" + done.incrementAndGet() + "/" + selected.size() + "] " + result.id() + " "
                        + result.outcome().value()
                        + (result.verdict() == Verdict.MET ? "" : " (" + result.verdict().value() + ")"));
                stderr.flush();
            }
        });

        Report report = new Report(Version.get(),
                new Report.EngineInfo(adapter.name(), adapter.version(), variant),
                List.of(new Report.CorpusInfo(loaded.name(), loaded.source(), loaded.reportModule())),
                caseFilter, results);
        ReportFiles.write(report, out);
        return summarize(report, stdout, failOnUnexpectedPass);
    }

    private int summarize(Report report, PrintWriter stdout, boolean failOnUnexpectedPass) {
        List<String> counts = new ArrayList<>();
        for (Outcome outcome : Outcome.values()) {
            long count = report.count(outcome);
            if (count > 0) {
                counts.add(count + " " + outcome.value());
            }
        }
        stdout.println(report.engine().name() + " " + report.engine().version() + ": " + report.cases().size()
                + " cases: " + String.join(", ", counts));
        List<CaseResult> regressions = report.withVerdict(Verdict.REGRESSION);
        List<CaseResult> unexpected = report.withVerdict(Verdict.UNEXPECTED_PASS);
        if (!regressions.isEmpty()) {
            stdout.println("regressions (" + regressions.size() + "): " + ids(regressions));
        }
        if (!unexpected.isEmpty()) {
            stdout.println("unexpected passes (" + unexpected.size() + ", " + (failOnUnexpectedPass ? "fails the run"
                    : "warning") + "): " + ids(unexpected));
        }
        stdout.println("report: " + out);
        stdout.flush();
        return regressions.isEmpty() && (unexpected.isEmpty() || !failOnUnexpectedPass) ? 0 : 1;
    }

    private static String ids(List<CaseResult> results) {
        return String.join(", ", results.stream().map(CaseResult::id).toList());
    }

    private boolean parseUnexpectedPass() {
        return switch (unexpectedPass) {
            case "fail" -> true;
            case "warn" -> false;
            default -> throw new MtrException("--unexpected-pass must be 'fail' or 'warn', got '" + unexpectedPass + "'");
        };
    }

    private static Duration parseDuration(String text) {
        Matcher matcher = DURATION.matcher(text.trim());
        if (!matcher.matches()) {
            throw new MtrException("--timeout must be a number with ms, s or m, got '" + text + "'");
        }
        long amount = Long.parseLong(matcher.group(1));
        String unit = matcher.group(2) == null ? "s" : matcher.group(2);
        if (amount == 0) {
            throw new MtrException("--timeout must be positive, got '" + text + "'");
        }
        return switch (unit) {
            case "ms" -> Duration.ofMillis(amount);
            case "m" -> Duration.ofMinutes(amount);
            default -> Duration.ofSeconds(amount);
        };
    }
}
