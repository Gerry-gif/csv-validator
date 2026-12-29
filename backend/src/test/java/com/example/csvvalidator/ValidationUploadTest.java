package com.example.csvvalidator;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.ConfigurableTransactionManager;
import org.springframework.transaction.TransactionExecution;
import org.springframework.transaction.TransactionExecutionListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ValidationUploadTest {
    private static final String HEADER = "name,email,department\n";

    @TempDir static Path root;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired JsonMapper json;

    @DynamicPropertySource
    static void isolatedDataDirectory(DynamicPropertyRegistry properties) throws IOException {
        Path directory = Files.createTempDirectory(root, "sqlite-");
        properties.add("app.data-dir", directory::toString);
    }

    @Test
    void sampleReturnsAndPersistsOneTaskWithAllSixRows() throws Exception {
        var response = upload(Files.readAllBytes(Path.of("../samples/sample.csv")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("sample.csv"))
                .andExpect(jsonPath("$.totalCount").value(6))
                .andExpect(jsonPath("$.validCount").value(3))
                .andExpect(jsonPath("$.invalidCount").value(3))
                .andExpect(jsonPath("$.records[2].email").value("ZHANGSAN@example.com"))
                .andExpect(jsonPath("$.records[2].errors[0]").value("邮箱重复"))
                .andExpect(jsonPath("$.records[3].errors[0]").value("姓名不能为空"))
                .andExpect(jsonPath("$.records[4].errors[0]").value("邮箱格式错误"))
                .andExpect(jsonPath("$.records[5].name").value("孙七,实习"))
                .andReturn().getResponse();
        var task = json.readTree(response.getContentAsByteArray());
        long id = task.get("id").asLong();
        long uploadedAt = Instant.parse(task.get("uploadedAt").asString()).toEpochMilli();
        assertThat(id).isPositive();
        assertCounts(1, 6);
        assertThat(db.queryForObject("""
                SELECT count(*) FROM validation_task
                WHERE id=? AND file_name='sample.csv' AND uploaded_at=?
                  AND total_count=6 AND valid_count=3 AND invalid_count=3
                """, Integer.class, id, uploadedAt)).isEqualTo(1);

        var rows = task.get("records");
        assertThat(rows.size()).isEqualTo(6);
        var saved = db.queryForList("SELECT * FROM validation_record ORDER BY record_no");
        for (int i = 0; i < 6; i++) {
            var row = rows.get(i);
            assertThat(row.get("recordNo").asInt()).isEqualTo(i + 1);
            boolean valid = i == 0 || i == 1 || i == 5;
            assertThat(row.get("valid").asBoolean()).isEqualTo(valid);
            assertThat(row.get("errors").size()).isEqualTo(valid ? 0 : 1);
            assertThat(((Number) saved.get(i).get("task_id")).longValue()).isEqualTo(id);
            assertThat(((Number) saved.get(i).get("record_no")).intValue()).isEqualTo(i + 1);
            assertThat(saved.get(i))
                    .containsEntry("name", row.get("name").asString())
                    .containsEntry("email", row.get("email").asString())
                    .containsEntry("department", row.get("department").asString());
            assertThat(json.readTree((String) saved.get(i).get("errors"))).isEqualTo(row.get("errors"));
        }
    }

    @Test
    void wrongColumnCountAtEndRejectsTheWholeFile() throws Exception {
        upload((HEADER + "\"张\n三\",a@b.c,\n  \n李四,d@e.f").getBytes(UTF_8))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("COLUMN_COUNT_MISMATCH"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.lineNumber").value(5));
        assertCounts(0, 0);
    }

    @Test
    void rejectsMissingOrMultipleFilesInsteadOfSilentlyPickingOne() throws Exception {
        var file = new MockMultipartFile("file", "sample.csv", "text/csv", HEADER.getBytes(UTF_8));
        var other = new MockMultipartFile("other", "extra.csv", "text/csv", HEADER.getBytes(UTF_8));
        mvc.perform(multipart("/api/validations")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILE_REQUIRED"));
        mvc.perform(multipart("/api/validations").file(other)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILE_REQUIRED"));
        mvc.perform(multipart("/api/validations").file(file).file(file)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MULTIPLE_FILES"));
        mvc.perform(multipart("/api/validations").file(file).file(other)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MULTIPLE_FILES"));
        assertCounts(0, 0);
    }

    @Test
    void incompatibleAcceptIsRejectedBeforeSaving() throws Exception {
        var sample = Files.readAllBytes(Path.of("../samples/sample.csv"));
        var file = new MockMultipartFile("file", "sample.csv", "text/csv", sample);
        mvc.perform(multipart("/api/validations").file(file).accept("text/plain"))
                .andExpect(status().isNotAcceptable());
        assertCounts(0, 0);
    }

    @Test
    void headerOnlyCreatesAnEmptyTask() throws Exception {
        upload(HEADER.getBytes(UTF_8)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalCount").value(0))
                .andExpect(jsonPath("$.validCount").value(0))
                .andExpect(jsonPath("$.invalidCount").value(0))
                .andExpect(jsonPath("$.records").isEmpty());
        assertCounts(1, 0);
    }

    @Test
    void repeatedUploadsDoNotShareEmailsOrReplaceHistory() throws Exception {
        for (int i = 0; i < 2; i++) {
            upload((HEADER + "张三,a@b.c,").getBytes(UTF_8)).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.validCount").value(1));
        }
        assertCounts(2, 2);
    }

    @Test
    void secondInsertFailureRollsBackTaskAndFirstRowButKeepsPreviousUpload() throws Exception {
        upload((HEADER + "原记录,a@b.c,").getBytes(UTF_8)).andExpect(status().isCreated());
        db.execute("""
                CREATE TRIGGER fail_second_row BEFORE INSERT ON validation_record
                WHEN NEW.record_no = 2
                BEGIN SELECT RAISE(ABORT, 'force second insert failure'); END
                """);
        upload((HEADER + "张三,a@b.c,\n李四,d@e.f,").getBytes(UTF_8))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").isNotEmpty());
        assertCounts(1, 1);
        assertThat(db.queryForObject("SELECT name FROM validation_record", String.class)).isEqualTo("原记录");
    }

    @Test
    void busyCommitNeverPersistsFailedUpload(@Autowired HikariDataSource pool,
                                             @Autowired ConfigurableTransactionManager transactions) throws Exception {
        upload((HEADER + "原记录,a@b.c,").getBytes(UTF_8)).andExpect(status().isCreated());
        var tasks = db.queryForList("SELECT * FROM validation_task");
        var rows = db.queryForList("SELECT * FROM validation_record");
        db.execute("PRAGMA busy_timeout = 0");

        // 独立连接在回滚日志模式下持有读锁，允许写入但阻止 COMMIT。
        try (var reader = DriverManager.getConnection(pool.getJdbcUrl());
             var statement = reader.createStatement()) {
            reader.setAutoCommit(false);
            try (var result = statement.executeQuery("SELECT count(*) FROM validation_task")) {
                assertThat(result.next()).isTrue();
                assertThat(result.getInt(1)).isEqualTo(1);
            }
            var listener = new TransactionExecutionListener() {
                @Override
                public void beforeCommit(TransactionExecution transaction) {
                    assertCounts(2, 3);
                    // 在首次提交失败后、连接恢复自动提交前精准释放读锁。
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCompletion(int status) {
                            JdbcUtils.closeConnection(reader);
                        }
                    });
                }
            };
            transactions.addListener(listener);
            try {
                upload((HEADER + "失败甲,x@b.c,\n失败乙,y@b.c,").getBytes(UTF_8))
                        .andExpect(status().isServiceUnavailable())
                        .andExpect(jsonPath("$.code").value("DATABASE_BUSY"));
                assertThat(reader.isClosed()).isTrue();
            } finally {
                transactions.getTransactionExecutionListeners().remove(listener);
            }
        }

        assertThat(db.queryForList("SELECT * FROM validation_task")).isEqualTo(tasks);
        assertThat(db.queryForList("SELECT * FROM validation_record")).isEqualTo(rows);
        upload((HEADER + "恢复后,b@b.c,").getBytes(UTF_8)).andExpect(status().isCreated());
        assertCounts(2, 2);
        assertThat(db.queryForList("SELECT name FROM validation_record ORDER BY task_id", String.class))
                .containsExactly("原记录", "恢复后");
    }

    private ResultActions upload(byte[] content) throws Exception {
        var file = new MockMultipartFile("file", "sample.csv", "text/csv", content);
        return mvc.perform(multipart("/api/validations").file(file));
    }

    private void assertCounts(int tasks, int rows) {
        assertThat(db.queryForObject("SELECT count(*) FROM validation_task", Integer.class)).isEqualTo(tasks);
        assertThat(db.queryForObject("SELECT count(*) FROM validation_record", Integer.class)).isEqualTo(rows);
    }
}
