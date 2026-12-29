package com.example.csvvalidator;

import java.time.Instant;
import java.util.List;

record ValidationResult(long id, String fileName, Instant uploadedAt, int totalCount,
                        int validCount, int invalidCount, List<ValidationRecord> records) {
    ValidationResult {
        records = List.copyOf(records);
    }
}
