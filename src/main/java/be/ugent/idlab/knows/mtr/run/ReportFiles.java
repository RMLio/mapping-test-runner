package be.ugent.idlab.knows.mtr.run;

import be.ugent.idlab.knows.mtr.MtrException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/** Reads and writes {@code report.json}. */
public final class ReportFiles {
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private ReportFiles() {
    }

    /** Writes a report as JSON. */
    public static void write(Report report, Path file) {
        try {
            Files.createDirectories(Objects.requireNonNull(file.toAbsolutePath().getParent()));
            MAPPER.writeValue(file.toFile(), report);
        } catch (IOException e) {
            throw new MtrException("cannot write " + file + ": " + e.getMessage(), e);
        }
    }

    /** Reads a report written by {@link #write}. */
    public static Report read(Path file) {
        try {
            return MAPPER.readValue(file.toFile(), Report.class);
        } catch (IOException e) {
            throw new MtrException("cannot read report " + file + ": " + e.getMessage(), e);
        }
    }
}
