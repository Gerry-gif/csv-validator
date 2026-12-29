package com.example.csvvalidator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

final class CsvExporter {
    private CsvExporter() {}

    static byte[] render(List<ValidationRecord> rows, boolean valid) {
        var csv = new StringBuilder("\uFEFF");
        try (var printer = new CSVPrinter(csv, CSVFormat.RFC4180)) {
            if (valid) {
                printer.printRecord("name", "email", "department");
            } else {
                printer.printRecord("name", "email", "department", "record_no", "errors");
            }
            for (var row : rows) {
                if (row.valid() != valid) {
                    continue;
                }
                printer.print(row.name());
                printer.print(row.email());
                printer.print(row.department());
                if (!valid) {
                    printer.print(row.recordNo());
                    printer.print(String.join("；", row.errors()));
                }
                printer.println();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }
}
