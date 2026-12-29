package com.example.csvvalidator;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HealthController {
    private final JdbcClient jdbc;

    HealthController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/health")
    Health health() {
        String version = jdbc.sql("SELECT sqlite_version()").query(String.class).single();
        return new Health("UP", version);
    }

    record Health(String status, String sqliteVersion) {}
}
