package com.example.csvvalidator;

import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class ValidationService {
    private final CsvValidator validator;
    private final ValidationRepository repository;
    private final TransactionTemplate transactions;

    ValidationService(CsvValidator validator, ValidationRepository repository, TransactionTemplate transactions) {
        this.validator = validator;
        this.repository = repository;
        this.transactions = transactions;
    }

    ValidationResult validate(String fileName, byte[] content) {
        Instant uploadedAt = Instant.ofEpochMilli(System.currentTimeMillis());
        var rows = validator.validate(content);
        int valid = (int) rows.stream().filter(ValidationRecord::valid).count();
        return transactions.execute(status -> {
            long id = repository.insertTask(fileName, uploadedAt, rows.size(), valid);
            repository.insertRecords(id, rows);
            return new ValidationResult(id, fileName, uploadedAt, rows.size(), valid, rows.size() - valid, rows);
        });
    }

    List<ValidationSummary> history() {
        return repository.listTasks();
    }

    ValidationResult detail(long id) {
        return repository.findTask(id);
    }
}
