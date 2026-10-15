package be.ugent.idlab.knows.mtr.cli;

import be.ugent.idlab.knows.mtr.corpus.Corpora;
import be.ugent.idlab.knows.mtr.corpus.OverlayReader;
import be.ugent.idlab.knows.mtr.corpus.Source;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** {@code mtr fetch}: downloads the pinned commits of the built-in corpora into the cache. */
@Command(name = "fetch", mixinStandardHelpOptions = true,
        description = "Downloads the built-in corpora at their pinned commits into the cache."
                + " Exit status 0, or 2 when a corpus cannot be fetched.")
public final class FetchCommand implements Callable<Integer> {
    @Spec
    private CommandSpec spec;

    @Parameters(paramLabel = "<name>", arity = "0..*", description = "The corpora to fetch (default: all).")
    private List<String> names = new ArrayList<>();

    @Option(names = "--cache", paramLabel = "<dir>",
            description = "The cache folder (default: $MTR_CACHE, else ~/.cache/mapping-test-runner).")
    private Path cache;

    @Override
    public Integer call() {
        PrintWriter stdout = spec.commandLine().getOut();
        Path cacheDir = cache == null ? Corpora.defaultCache() : cache;
        List<String> selected = names.isEmpty() ? Corpora.names() : names;
        selected.forEach(Corpora::overlay);
        for (String name : selected) {
            boolean fetched = Corpora.fetch(name, cacheDir);
            Source source = OverlayReader.read(Corpora.overlay(name)).source();
            stdout.println(source == null ? name + ": in the runner" : name + " " + source.commit() + " "
                    + (fetched ? "fetched" : "cached") + ": " + Corpora.folder(name, source, cacheDir));
            stdout.flush();
        }
        return 0;
    }
}
