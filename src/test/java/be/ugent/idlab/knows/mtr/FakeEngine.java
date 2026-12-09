package be.ugent.idlab.knows.mtr;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;

/**
 * A stand-in engine for the end-to-end tests. Its "mapping" is a script of directives, one per line, run in the
 * working directory:
 *
 * <ul>
 * <li>{@code default <file>}: copies a file of the working directory to the default output;</li>
 * <li>{@code directory <file> [<file>]}: writes the default output as a folder with one part per file;</li>
 * <li>{@code target <path> <file>}: copies a file to another path of the working directory;</li>
 * <li>{@code inprogress}: leaves an unfinished part file next to the default output;</li>
 * <li>{@code absent <path>}: fails when the path exists in the working directory;</li>
 * <li>{@code fail <message>}: writes the message to stderr and exits with status 1;</li>
 * <li>{@code report <file>}: copies a file to the RER report path ({@code -r});</li>
 * <li>{@code marker <name>}: writes a file that holds no RDF (such as {@code _SUCCESS}) into the default output folder;</li>
 * <li>{@code pid <file>}: writes the process id to a file;</li>
 * <li>{@code print <text>} and {@code warn <text>}: write a line to stdout or stderr;</li>
 * <li>{@code sleep <ms>}: sleeps;</li>
 * <li>{@code listen <url> <count>}: connects to a WebSocket server and appends each message, with a newline, to the
 * default output; the next directive runs once count messages arrived;</li>
 * <li>a line that starts with {@code #} is a comment.</li>
 * </ul>
 *
 * The option {@code --fail-all} (a variant) makes the engine fail before it reads the mapping.
 */
public final class FakeEngine {
    private FakeEngine() {
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        Path mapping = null;
        Path output = null;
        Path report = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "-m" -> mapping = Path.of(args[++i]);
                case "-o" -> output = Path.of(args[++i]);
                case "-r" -> report = Path.of(args[++i]);
                case "--fail-all" -> {
                    System.err.println("variant makes every case fail");
                    System.exit(3);
                }
                default -> {
                }
            }
        }
        for (String line : Files.readAllLines(mapping)) {
            String[] words = line.trim().split(" ", 3);
            if (words[0].startsWith("#")) {
                continue;
            }
            switch (words[0]) {
                case "default" -> {
                    Files.createDirectories(output.getParent());
                    Files.copy(Path.of(words[1]), output, StandardCopyOption.REPLACE_EXISTING);
                }
                case "directory" -> {
                    Path part = output.resolve("bucket").resolve("part-0");
                    Files.createDirectories(part.getParent());
                    Files.copy(Path.of(words[1]), part, StandardCopyOption.REPLACE_EXISTING);
                    if (words.length > 2) {
                        Path second = output.resolve("bucket2").resolve("part-0");
                        Files.createDirectories(second.getParent());
                        Files.copy(Path.of(words[2]), second, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
                case "target" -> {
                    Path target = Path.of(words[1]);
                    if (target.getParent() != null) {
                        Files.createDirectories(target.getParent());
                    }
                    Files.copy(Path.of(words[2]), target, StandardCopyOption.REPLACE_EXISTING);
                }
                case "inprogress" -> {
                    Files.createDirectories(output.getParent());
                    Files.writeString(output.resolveSibling(".part-0.inprogress.1234"), "");
                }
                case "absent" -> {
                    if (Files.exists(Path.of(words[1]))) {
                        System.err.println(words[1] + " is present in the working directory");
                        System.exit(4);
                    }
                }
                case "fail" -> {
                    System.err.println(String.join(" ", List.of(words).subList(1, words.length)));
                    System.exit(1);
                }
                case "report" -> Files.copy(Path.of(words[1]), Objects.requireNonNull(report, "report needs -r"),
                        StandardCopyOption.REPLACE_EXISTING);
                case "marker" -> {
                    Path marker = output.resolve("bucket").resolve(words[1]);
                    Files.createDirectories(marker.getParent());
                    Files.writeString(marker, "not RDF");
                }
                case "pid" -> Files.writeString(Path.of(words[1]), String.valueOf(ProcessHandle.current().pid()));
                case "print" -> System.out.println(words.length > 1 ? String.join(" ", List.of(words).subList(1, words.length)) : "");
                case "warn" -> System.err.println(String.join(" ", List.of(words).subList(1, words.length)));
                case "sleep" -> Thread.sleep(Long.parseLong(words[1]));
                case "listen" -> listen(URI.create(words[1]), Integer.parseInt(words[2]), output);
                default -> {
                    System.err.println("unknown directive: " + line);
                    System.exit(5);
                }
            }
        }
    }

    private static void listen(URI url, int count, Path output) throws IOException, InterruptedException {
        Files.createDirectories(output.getParent());
        CountDownLatch received = new CountDownLatch(count);
        WebSocket.Listener listener = new WebSocket.Listener() {
            private final StringBuilder message = new StringBuilder();

            @Override
            public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
                message.append(data);
                if (last) {
                    try {
                        Files.writeString(output, message + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                                StandardOpenOption.APPEND);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                    message.setLength(0);
                    received.countDown();
                }
                socket.request(1);
                return null;
            }
        };
        HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(url, listener).join();
        received.await();
    }
}
