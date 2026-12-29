package com.example.csvvalidator;

import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class ValidationRepository {
    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    ValidationRepository(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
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
