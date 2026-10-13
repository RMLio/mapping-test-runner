package be.ugent.idlab.knows.mtr.corpus;

import be.ugent.idlab.knows.mtr.CsvFiles;
import be.ugent.idlab.knows.mtr.MtrException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/**
 * Reads the upstream {@code metadata.csv} of a corpus: the columns
 * {@code ID,title,description,specification,[base_iri,]mapping,input_format1..n,output_format1..n,input1..n,output1..n,error}.
 */
public final class MetadataReader {

    /**
     * A row of the metadata as written upstream.
     *
     * @param id            the case id
     * @param title         the title
     * @param description   the description
     * @param specification the specification module
     * @param baseIri       the base IRI, or null when the column is absent or empty
     * @param mapping       the mapping file
     * @param inputs        the input files
     * @param outputs       the expected output files
     * @param error         whether upstream marks the case as an error case
     */
    public record Row(String id, String title, String description, String specification, String baseIri,
            String mapping, List<CaseInput> inputs, List<ExpectedOutput> outputs, boolean error) {

        /** Keeps immutable copies of the lists. */
        public Row {
            inputs = List.copyOf(inputs);
            outputs = List.copyOf(outputs);
        }
    }

    /** A case id is also a folder name, so it holds no separator, space or leading dot. */
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9_-][A-Za-z0-9_.-]*");

    private MetadataReader() {
    }

    /**
     * Reads a {@code metadata.csv}.
     *
     * @param file the CSV file
     * @return the rows by case id, in file order
     */
    public static Map<String, Row> read(Path file) {
        try (CSVParser parser = CsvFiles.open(file)) {
            if (!parser.getHeaderMap().containsKey("ID")) {
                throw new MtrException(file + ": the header has no 'ID' column");
            }
            Map<String, Row> rows = new LinkedHashMap<>();
            for (CSVRecord record : parser) {
                Row row = row(file, record);
                if (rows.put(row.id(), row) != null) {
                    throw new MtrException(location(file, record) + ": duplicate case id " + row.id());
                }
            }
            return rows;
        } catch (IOException | UncheckedIOException e) {
            throw new MtrException("cannot read " + file + ": " + e.getMessage(), e);
        }
    }

    private static Row row(Path file, CSVRecord record) {
        String id = value(record, "ID");
        if (id == null) {
            throw new MtrException(location(file, record) + ": empty case id");
        }
        if (!SAFE_ID.matcher(id).matches()) {
            throw new MtrException(location(file, record) + ": case id '" + id
                    + "' must be a safe folder name (letters, digits, '_', '-' and '.', not starting with '.')");
        }
        String mapping = value(record, "mapping");
        if (mapping == null) {
            throw new MtrException(location(file, record) + ": case " + id + " has no mapping");
        }
        List<CaseInput> inputs = new ArrayList<>();
        List<ExpectedOutput> outputs = new ArrayList<>();
        for (int n = 1; record.isMapped("input" + n) || record.isMapped("output" + n); n++) {
            String input = value(record, "input" + n);
            if (input != null) {
                inputs.add(new CaseInput(input, value(record, "input_format" + n)));
            }
            String output = value(record, "output" + n);
            if (output != null) {
                outputs.add(ExpectedOutput.of(output, value(record, "output_format" + n)));
            }
        }
        return new Row(id, unquote(value(record, "title")), unquote(value(record, "description")),
                value(record, "specification"), value(record, "base_iri"), mapping, inputs, outputs,
                error(file, record, id));
    }

    private static boolean error(Path file, CSVRecord record, String id) {
        String error = value(record, "error");
        if (error == null || error.equalsIgnoreCase("false")) {
            return false;
        }
        if (error.equalsIgnoreCase("true")) {
            return true;
        }
        throw new MtrException(location(file, record) + ": case " + id + ": 'error' must be true or false, got '"
                + error + "'");
    }

    private static String value(CSVRecord record, String column) {
        if (!record.isMapped(column) || !record.isSet(column)) {
            return null;
        }
        String value = record.get(column).trim();
        return value.isEmpty() ? null : value;
    }

    /** Upstream writes some titles and descriptions with a doubled pair of quotes, which survive CSV parsing. */
    private static String unquote(String text) {
        if (text != null && text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
            return text.substring(1, text.length() - 1);
        }
        return text;
    }

    private static String location(Path file, CSVRecord record) {
        return file + ", row " + record.getRecordNumber();
    }
}
