package be.ugent.idlab.knows.mtr;

import java.io.IOException;
import java.io.StringWriter;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Builds small corpora, engine files and command line runs for the tests. */
public final class Fixture {
    public static final String HEADER = "ID,title,description,specification,base_iri,mapping,input_format1,"
            + "input_format2,input_format3,output_format1,output_format2,output_format3,input1,input2,input3,"
            + "output1,output2,output3,error";

    private final Path dir;
    private final List<String> rows = new ArrayList<>();

    public Fixture(Path dir) throws IOException {
        this.dir = dir;
        Files.createDirectories(dir);
    }

    public Path dir() {
        return dir;
    }

    /** Adds a case folder with files, and a metadata row with the given outputs (file names) and error flag. */
    public Fixture addCase(String id, Map<String, String> files, List<String> outputs, boolean error)
            throws IOException {
        for (Map.Entry<String, String> file : files.entrySet()) {
            write(dir.resolve(id).resolve(file.getKey()), file.getValue());
        }
        rows.add(row(id, "mod", "mapping.ttl", outputs, error));
        return this;
    }

    public static String row(String id, String specification, String mapping, List<String> outputs, boolean error) {
        String out1 = outputs.size() > 0 ? outputs.get(0) : "";
        String out2 = outputs.size() > 1 ? outputs.get(1) : "";
        return String.join(",", id, "\"title of " + id + "\"", "\"description, with a comma\"", specification,
                "http://example.com/", mapping, "", "", "", out1.isEmpty() ? "" : "application/n-quads",
                out2.isEmpty() ? "" : "application/n-quads", "", "", "", "", out1, out2, "", String.valueOf(error));
    }

    /** Writes metadata.csv with the rows added so far and returns the corpus folder. */
    public Path finish() throws IOException {
        write(dir.resolve("metadata.csv"), HEADER + "\n" + String.join("\n", rows) + "\n");
        return dir;
    }

    public static void write(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    /** Writes an engine file that runs {@link FakeEngine}, and returns the arguments that set its variables. */
    public static List<String> fakeEngine(Path file) throws IOException {
        write(file, """
                name: fake
                version: "1.2.3"
                vars: {java: null, classpath: null}
                command: ["{java}", -cp, "{classpath}", be.ugent.idlab.knows.mtr.FakeEngine, -m, "{mapping_file}",
                          -o, "{output_file}", -r, "{report_file}", "{variant}"]
                variants:
                  fail-all: [--fail-all]
                """);
        return fakeEngineVariables();
    }

    public static List<String> fakeEngineVariables() {
        try {
            Path classes = Path.of(FakeEngine.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return List.of("--set", "java=" + Path.of(System.getProperty("java.home"), "bin", "java"),
                    "--set", "classpath=" + classes);
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The result of a command line run. */
    public record Run(int status, String out, String err) {
        public Run {
            out = out.replace("\r\n", "\n");
            err = err.replace("\r\n", "\n");
        }
    }

    public static Run mtr(String... args) {
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        int status = Main.execute(new java.io.PrintWriter(out), new java.io.PrintWriter(err), args);
        return new Run(status, out.toString(), err.toString());
    }
}
