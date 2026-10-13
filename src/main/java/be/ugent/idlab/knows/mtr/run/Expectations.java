package be.ugent.idlab.knows.mtr.run;

import be.ugent.idlab.knows.mtr.CsvFiles;
import be.ugent.idlab.knows.mtr.MtrException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/**
 * The known failures of an engine, read from {@code expected-results.csv} with the columns
 * {@code testcase_id,status,notes}. A case that the file does not list is expected to pass.
 */
public final class Expectations {
    private static final Expectations NONE = new Expectations(Map.of());

    private final Map<String, Expectation> byId;

    private Expectations(Map<String, Expectation> byId) {
        this.byId = byId;
    }

    /** Returns expectations that list nothing: every case is expected to pass. */
    public static Expectations none() {
        return NONE;
    }

    /**
     * Reads an expectations file.
     *
     * @param file the CSV file
     * @return the expectations
     * @throws MtrException when the file is malformed
     */
    public static Expectations read(Path file) {
        try (CSVParser parser = CsvFiles.open(file)) {
            for (String column : new String[] {"testcase_id", "status"}) {
                if (!parser.getHeaderMap().containsKey(column)) {
                    throw new MtrException(file + ": the header has no '" + column + "' column");
                }
            }
            Map<String, Expectation> byId = new LinkedHashMap<>();
            for (CSVRecord record : parser) {
                String id = record.get("testcase_id").trim();
                Expectation expectation = new Expectation(status(file, record, id),
                        record.isSet("notes") ? record.get("notes").trim() : "");
                if (id.isEmpty() || byId.put(id, expectation) != null) {
                    throw new MtrException(file + ", row " + record.getRecordNumber() + ": "
                            + (id.isEmpty() ? "empty testcase_id" : "duplicate testcase_id " + id));
                }
            }
            return new Expectations(byId);
        } catch (IOException | UncheckedIOException e) {
            throw new MtrException("cannot read " + file + ": " + e.getMessage(), e);
        }
    }

    private static Expectation.Status status(Path file, CSVRecord record, String id) {
        String status = record.get("status").trim();
        return switch (status) {
            case "failed" -> Expectation.Status.FAILED;
            case "inapplicable" -> Expectation.Status.INAPPLICABLE;
            default -> throw new MtrException(file + ", row " + record.getRecordNumber() + ": " + id
                    + " has status '" + status + "'; list only 'failed' or 'inapplicable'");
        };
    }

    /** Returns the expectation of a case. */
    public Expectation of(String caseId) {
        return byId.getOrDefault(caseId, Expectation.PASS);
    }

    /** Returns the ids of the listed cases. */
    public Set<String> ids() {
        return byId.keySet();
    }
}
