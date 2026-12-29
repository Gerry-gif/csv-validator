package com.example.csvvalidator;

import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class ValidationRepository {
    private static final RowMapper<ValidationSummary> SUMMARY = (row, index) -> new ValidationSummary(
            row.getLong("id"), row.getString("file_name"), Instant.ofEpochMilli(row.getLong("uploaded_at")),
            row.getInt("total_count"), row.getInt("valid_count"), row.getInt("invalid_count"));
    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    ValidationRepository(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    List<ValidationSummary> listTasks() {
        return jdbc.query("SELECT * FROM validation_task ORDER BY uploaded_at DESC, id DESC", SUMMARY);
    }

    ValidationResult findTask(long id) {
        var task = jdbc.queryForObject("SELECT * FROM validation_task WHERE id = ?", SUMMARY, id);
        var records = jdbc.query("""
                SELECT record_no, name, email, department, errors FROM validation_record
                WHERE task_id = ? ORDER BY record_no
                """, (row, index) -> new ValidationRecord(
                row.getInt("record_no"), row.getString("name"), row.getString("email"),
                row.getString("department"), List.of(json.readValue(row.getString("errors"), String[].class))), id);
        return new ValidationResult(id, task.fileName(), task.uploadedAt(), task.totalCount(),
                task.validCount(), task.invalidCount(), records);
    }

    long insertTask(String fileName, Instant uploadedAt, int total, int valid) {
        return jdbc.queryForObject("""
                INSERT INTO validation_task (file_name, uploaded_at, total_count, valid_count, invalid_count)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, Long.class, fileName, uploadedAt.toEpochMilli(), total, valid, total - valid);
    }

    void insertRecords(long taskId, List<ValidationRecord> records) {
        if (records.isEmpty()) {
            return;
        }
        jdbc.batchUpdate("""
                INSERT INTO validation_record (task_id, record_no, name, email, department, errors)
                VALUES (?, ?, ?, ?, ?, ?)
                """, records, 500, (statement, row) -> {
            statement.setLong(1, taskId);
            statement.setInt(2, row.recordNo());
            statement.setString(3, row.name());
            statement.setString(4, row.email());
            statement.setString(5, row.department());
            statement.setString(6, json.writeValueAsString(row.errors()));
        });
    }
}
