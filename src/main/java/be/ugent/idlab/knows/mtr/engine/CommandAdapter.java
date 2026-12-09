package be.ugent.idlab.knows.mtr.engine;

import be.ugent.idlab.knows.mtr.MtrException;
import be.ugent.idlab.knows.mtr.YamlConfig;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Runs an engine through its command line. The engine is described by a YAML file:
 *
 * <pre>
 * name: my-engine
 * version: "1.0"                  # a literal (named values allowed), or {command: [my-engine, --version]}: its first output line
 * vars: {jar: null}               # named values, overridable with --set; null requires a value
 * command: [java, -jar, "{jar}", -m, "{mapping_file}", -o, "{output_file}", -r, "{report_file}", "{variant}"]
 * variants: {fast: [--fast]}      # inserted at "{variant}"
 * </pre>
 *
 * The command is a list of arguments, run without a shell, in the working directory of the case.
 * The placeholders are {@code {mapping_file}}, {@code {output_file}}, {@code {report_file}} (where the engine may
 * write an RER report, as Turtle), {@code {serialization}} and {@code {base_iri}}, plus the named values.
 * Exit status 0 is a completed run, any other status a failure; a run that exceeds the timeout is killed.
 */
public final class CommandAdapter implements EngineAdapter {
    private static final Set<String> ROOT_KEYS = Set.of("name", "version", "vars", "command", "variants");
    private static final Set<String> VERSION_KEYS = Set.of("command");
    private static final Set<String> BUILT_INS = Set.of("mapping_file", "output_file", "report_file", "serialization",
            "base_iri");
    private static final String VARIANT = "{variant}";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z_][A-Za-z0-9_]*)}");
    private static final Duration VERSION_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration GRACE = Duration.ofSeconds(5);
    private static final Duration KILL_WAIT = Duration.ofSeconds(10);
    private static final int TAIL_LINES = 20;
    private static final int TAIL_CHARS = 2000;
    private static final int TAIL_BYTES = 65536;

    private final String name;
    private final String version;
    private final List<String> command;
    private final Map<String, List<String>> variants;
    private final Map<String, String> vars;

    private CommandAdapter(String name, String version, List<String> command, Map<String, List<String>> variants,
            Map<String, String> vars) {
        this.name = name;
        this.version = version;
        this.command = command;
        this.variants = variants;
        this.vars = vars;
    }

    /**
     * Loads an adapter from its YAML file.
     *
     * @param file      the YAML file
     * @param overrides values for the named variables, from {@code --set}
     * @return the adapter
     * @throws MtrException when the file is invalid, a variable has no value or the version command fails
     */
    public static CommandAdapter load(Path file, Map<String, String> overrides) {
        String where = file.toString();
        JsonNode root = YamlConfig.object(YamlConfig.read(file), where, ROOT_KEYS);
        String name = YamlConfig.string(root, "name", where, true);

        Map<String, String> vars = readVars(root.get("vars"), where);
        for (Map.Entry<String, String> override : overrides.entrySet()) {
            if (!vars.containsKey(override.getKey())) {
                throw new MtrException(where + ": --set " + override.getKey() + " has no matching entry in 'vars'"
                        + " (defined: " + String.join(", ", vars.keySet()) + ")");
            }
            vars.put(override.getKey(), absoluteIfPath(override.getValue()));
        }
        vars.forEach((key, value) -> {
            if (value == null) {
                throw new MtrException(where + ": variable '" + key + "' needs a value (--set " + key + "=...)");
            }
        });

        List<String> command = YamlConfig.strings(root, "command", where);
        if (command.isEmpty()) {
            throw new MtrException(where + ": missing 'command'");
        }
        Map<String, List<String>> variants = readVariants(root.get("variants"), where);
        validate(command, BUILT_INS, vars, true, where + ": command");
        variants.forEach((variant, args) -> validate(args, BUILT_INS, vars, false, where + ": variant " + variant));
        if (!variants.isEmpty() && !command.contains(VARIANT)) {
            throw new MtrException(where + ": 'variants' are defined but 'command' has no \"" + VARIANT + "\"");
        }
        String version = readVersion(root.get("version"), vars, where);
        return new CommandAdapter(name, version, command, variants, vars);
    }

    /**
     * Returns a value that names an existing file or folder relative to the current directory as an absolute path.
     * The engine runs in the working copy of each case, where the relative path would name nothing. A blank value
     * stays as it is.
     */
    private static String absoluteIfPath(String value) {
        if (value.isBlank()) {
            return value;
        }
        try {
            Path path = Path.of(value);
            return !path.isAbsolute() && Files.exists(path) ? path.toAbsolutePath().toString() : value;
        } catch (InvalidPathException e) {
            return value;
        }
    }

    private static Map<String, String> readVars(JsonNode node, String where) {
        Map<String, String> vars = new LinkedHashMap<>();
        if (node == null || node.isNull()) {
            return vars;
        }
        YamlConfig.object(node, where + ": vars", null);
        node.fields().forEachRemaining(e -> {
            String key = e.getKey();
            if (BUILT_INS.contains(key) || key.equals("variant")) {
                throw new MtrException(where + ": variable '" + key + "' is a built-in placeholder");
            }
            if (!PLACEHOLDER.matcher("{" + key + "}").matches()) {
                throw new MtrException(where + ": '" + key + "' is not a valid variable name");
            }
            JsonNode value = e.getValue();
            if (!value.isNull() && !value.isValueNode()) {
                throw new MtrException(where + ": vars." + key + ": expected a string");
            }
            vars.put(key, value.isNull() ? null : value.asText());
        });
        return vars;
    }

    private static Map<String, List<String>> readVariants(JsonNode node, String where) {
        Map<String, List<String>> variants = new LinkedHashMap<>();
        if (node == null || node.isNull()) {
            return variants;
        }
        YamlConfig.object(node, where + ": variants", null);
        node.fieldNames().forEachRemaining(
                variant -> variants.put(variant, YamlConfig.strings(node, variant, where + ": variants")));
        return variants;
    }

    private static String readVersion(JsonNode node, Map<String, String> vars, String where) {
        if (node == null || node.isNull()) {
            throw new MtrException(where + ": missing 'version'");
        }
        if (node.isValueNode()) {
            List<String> literal = List.of(node.asText());
            validate(literal, Set.of(), vars, false, where + ": version");
            return substitute(literal, Map.of(), vars).get(0);
        }
        YamlConfig.object(node, where + ": version", VERSION_KEYS);
        List<String> command = YamlConfig.strings(node, "command", where + ": version");
        if (command.isEmpty()) {
            throw new MtrException(where + ": version.command is empty");
        }
        validate(command, Set.of(), vars, false, where + ": version.command");
        List<String> args = substitute(command, Map.of(), vars);
        Path stdout = null;
        try {
            stdout = Files.createTempFile("mtr-version", ".txt");
            Process process = new ProcessBuilder(args).redirectOutput(stdout.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            process.getOutputStream().close();
            if (!process.waitFor(VERSION_TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                stop(process);
                throw new MtrException(where + ": the version command " + args + " did not finish within "
                        + VERSION_TIMEOUT.toSeconds() + " s");
            }
            String first = Files.readAllLines(stdout, StandardCharsets.UTF_8).stream().map(String::strip)
                    .filter(line -> !line.isEmpty()).findFirst().orElse("");
            if (process.exitValue() != 0 || first.isEmpty()) {
                throw new MtrException(where + ": the version command " + args + " gave exit status "
                        + process.exitValue() + (first.isEmpty() ? " and no output on stdout" : ""));
            }
            return first;
        } catch (IOException e) {
            throw new MtrException(where + ": cannot run the version command " + args + ": " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MtrException(where + ": interrupted while reading the version", e);
        } finally {
            if (stdout != null) {
                try {
                    Files.deleteIfExists(stdout);
                } catch (IOException e) {
                    // a leftover temporary file is harmless
                }
            }
        }
    }

    private static void validate(List<String> args, Set<String> builtIns, Map<String, String> vars,
            boolean allowVariant, String where) {
        for (String arg : args) {
            if (arg.equals(VARIANT)) {
                if (!allowVariant) {
                    throw new MtrException(where + ": \"" + VARIANT + "\" is only allowed in 'command'");
                }
                continue;
            }
            Matcher matcher = PLACEHOLDER.matcher(arg);
            while (matcher.find()) {
                String placeholder = matcher.group(1);
                if (!builtIns.contains(placeholder) && !vars.containsKey(placeholder)) {
                    throw new MtrException(where + ": unknown placeholder {" + placeholder + "} in '" + arg + "'");
                }
            }
        }
    }

    private static List<String> substitute(List<String> args, Map<String, String> builtIns, Map<String, String> vars) {
        List<String> result = new ArrayList<>();
        for (String arg : args) {
            Matcher matcher = PLACEHOLDER.matcher(arg);
            StringBuilder out = new StringBuilder();
            while (matcher.find()) {
                String key = matcher.group(1);
                String value = builtIns.containsKey(key) ? builtIns.get(key) : vars.get(key);
                matcher.appendReplacement(out, Matcher.quoteReplacement(value));
            }
            matcher.appendTail(out);
            result.add(out.toString());
        }
        return result;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String version() {
        return version;
    }

    /**
     * Checks that a variant is defined.
     *
     * @param variant the variant name, or null for none
     * @throws MtrException when the adapter has no such variant
     */
    public void requireVariant(String variant) {
        if (variant != null && !variants.containsKey(variant)) {
            throw new MtrException("engine " + name + " has no variant '" + variant + "' (defined: "
                    + (variants.isEmpty() ? "none" : String.join(", ", variants.keySet())) + ")");
        }
    }

    /** Returns the command line for a request, with every placeholder filled in. */
    List<String> commandLine(RunRequest request) {
        requireVariant(request.variant());
        Map<String, String> builtIns = Map.of(
                "mapping_file", request.mapping().toAbsolutePath().toString(),
                "output_file", request.outputFile().toAbsolutePath().toString(),
                "report_file", request.reportFile().toAbsolutePath().toString(),
                "serialization", request.serialization(),
                "base_iri", request.baseIri());
        List<String> template = new ArrayList<>();
        for (String arg : command) {
            if (arg.equals(VARIANT)) {
                if (request.variant() != null) {
                    template.addAll(variants.get(request.variant()));
                }
            } else {
                template.add(arg);
            }
        }
        return substitute(template, builtIns, vars);
    }

    @Override
    public RunResult run(RunRequest request) {
        Process process = launch(request);
        try {
            if (!process.waitFor(request.timeout().toMillis(), TimeUnit.MILLISECONDS)) {
                stop(process);
                return RunResult.timeout("no result after " + request.timeout().toSeconds() + " s");
            }
            return ended(process, request);
        } catch (InterruptedException e) {
            stop(process);
            Thread.currentThread().interrupt();
            throw new MtrException("interrupted while running " + commandLine(request), e);
        }
    }

    @Override
    public StreamRun start(RunRequest request) {
        Process process = launch(request);
        return new StreamRun() {
            @Override
            public RunResult ended() {
                return process.isAlive() ? null : CommandAdapter.ended(process, request);
            }

            @Override
            public void stop() {
                CommandAdapter.stop(process);
            }
        };
    }

    /** Starts the command of a request in the working directory, with its console output in the log folder. */
    private Process launch(RunRequest request) {
        List<String> args = commandLine(request);
        try {
            Files.createDirectories(request.logDir());
            Process process = new ProcessBuilder(args).directory(request.workDir().toFile())
                    .redirectOutput(request.logDir().resolve("stdout.log").toFile())
                    .redirectError(request.logDir().resolve("stderr.log").toFile()).start();
            process.getOutputStream().close();
            return process;
        } catch (IOException e) {
            throw new MtrException("cannot run " + args + ": " + e.getMessage(), e);
        }
    }

    /** Returns the result of a process that has ended: completed on exit status 0, else failed. */
    private static RunResult ended(Process process, RunRequest request) {
        int status = process.exitValue();
        try {
            return status == 0 ? RunResult.completed()
                    : RunResult.failed("exit status " + status + tail(request.logDir().resolve("stderr.log")));
        } catch (IOException e) {
            throw new MtrException("cannot read the error output of the engine: " + e.getMessage(), e);
        }
    }

    /**
     * Stops a process and everything it started. The process and its descendants are asked to end first and get the
     * grace period together, so the shutdown hooks of an engine behind a wrapper script can complete its output too
     * (on Windows this ends them at once). Then whatever is left is killed, including descendants started meanwhile.
     * The descendants are listed before the process ends, since an ended process no longer has any. An interrupt
     * while waiting is kept for the caller.
     */
    private static void stop(Process process) {
        List<ProcessHandle> descendants = process.descendants().toList();
        boolean interrupted = Thread.interrupted();
        try {
            process.destroy();
            descendants.forEach(ProcessHandle::destroy);
            CompletableFuture<?>[] exits = Stream.concat(Stream.of(process.toHandle()), descendants.stream())
                    .map(ProcessHandle::onExit).toArray(CompletableFuture[]::new);
            CompletableFuture.allOf(exits).get(GRACE.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            interrupted = true;
        } catch (ExecutionException | TimeoutException e) {
            // the grace period is over: whatever is left is killed below
        }
        Stream.concat(descendants.stream(), process.descendants()).forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
        try {
            process.waitFor(KILL_WAIT.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            interrupted = true;
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Returns the end of a log file as ": " followed by its last lines, or an empty string when it is empty. */
    private static String tail(Path log) throws IOException {
        String text;
        try (SeekableByteChannel channel = Files.newByteChannel(log)) {
            channel.position(Math.max(0, channel.size() - TAIL_BYTES));
            ByteBuffer buffer = ByteBuffer.allocate((int) Math.min(TAIL_BYTES, channel.size()));
            while (buffer.hasRemaining() && channel.read(buffer) > 0) {
                // read until the buffer is full or the file ends
            }
            text = new String(buffer.array(), 0, buffer.position(), StandardCharsets.UTF_8).strip();
        }
        if (text.isEmpty()) {
            return "";
        }
        List<String> lines = text.lines().toList();
        String tail = String.join("\n", lines.subList(Math.max(0, lines.size() - TAIL_LINES), lines.size()));
        if (tail.length() > TAIL_CHARS) {
            tail = "..." + tail.substring(tail.length() - TAIL_CHARS);
        }
        return ":\n" + tail;
    }
}
