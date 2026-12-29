package com.example.csvvalidator;

import java.time.Instant;

record ValidationSummary(long id, String fileName, Instant uploadedAt, int totalCount,
                         int validCount, int invalidCount) {}
