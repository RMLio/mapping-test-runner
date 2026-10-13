package be.ugent.idlab.knows.mtr;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;

/** Opens the CSV files that the runner reads: UTF-8, with a header row, empty lines skipped. */
public final class CsvFiles {
    private CsvFiles() {
    }

    /**
     * Opens a CSV file; the caller closes the parser.
     *
     * @param file the file
     * @return a parser over the records after the header
     * @throws MtrException when the file cannot be read or parsed
     */
    public static CSVParser open(Path file) {
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (text.startsWith("﻿")) {
                text = text.substring(1);
            }
            return CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).setIgnoreEmptyLines(true).get()
                    .parse(new StringReader(text));
        } catch (IOException | IllegalArgumentException e) {
            throw new MtrException("cannot read " + file + ": " + e.getMessage(), e);
        }
    }
}
