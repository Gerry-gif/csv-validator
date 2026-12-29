package com.example.csvvalidator;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class CsvValidatorApplication {
    public static void main(String[] args) {
        SpringApplication.run(CsvValidatorApplication.class, args);
    }

    @Bean
    HikariDataSource dataSource(@Value("${app.data-dir}") Path directory) throws IOException {
        Path database = Files.createDirectories(directory).resolve("history.db").toAbsolutePath();
        var pool = new HikariDataSource();
        pool.setJdbcUrl("jdbc:sqlite:" + database);
        pool.setMaximumPoolSize(1);
        pool.setConnectionInitSql("PRAGMA foreign_keys = ON");
        return pool;
    }
}
