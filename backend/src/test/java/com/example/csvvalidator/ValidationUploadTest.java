package com.example.csvvalidator;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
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
        assertSaved(Files.readAllBytes(Path.of("../samples/sample.csv")), 3, List.of(
                new ExpectedRow("张三", "zhangsan@example.com", "研发", true),
                new ExpectedRow("李四", "lisi@example.com", "测试", true),
                new ExpectedRow("王五", "ZHANGSAN@example.com", "运营", false, "邮箱重复"),
                new ExpectedRow("", "empty@example.com", "研发", false, "姓名不能为空"),
                new ExpectedRow("赵六", "invalid-email", "财务", false, "邮箱格式错误"),
                new ExpectedRow("孙七,实习", "sunqi@example.com", "研发", true)));
    }

    @Test
    void mixedThousandRowsKeepOrderAndDuplicateDetectionAcrossBatches() throws Exception {
        var csv = new StringBuilder(HEADER);
        var expected = new ArrayList<ExpectedRow>();
        // 前 500 条按对排列。第一条缺姓名，第二条才占用该邮箱。
        for (int i = 1; i <= 250; i++) {
            String email = "User" + i + "@Example.com";
            csv.append(" ,").append(email).append(",\n");
            csv.append("\"员工").append(i).append(",实习\", ").append(email).append(" , 研发 \n");
            expected.add(new ExpectedRow("", email, "", false, "姓名不能为空"));
            expected.add(new ExpectedRow("员工" + i + ",实习", email, "研发", true));
        }
        // 第 501 条起重复前一批已合格的邮箱，空白行不占序号。
        for (int i = 1; i <= 250; i++) {
            String email = "user" + i + "@example.com";
            csv.append("重复,").append(email).append(",运营\n  \n,, \n");
            expected.add(new ExpectedRow("重复", email, "运营", false, "邮箱重复"));
            expected.add(new ExpectedRow("", "", "", false, "姓名不能为空", "邮箱不能为空"));
        }
        assertThat(expected).hasSize(1000);
        assertSaved(csv.toString().getBytes(UTF_8), 250, expected);
    }

    @ParameterizedTest
    @ValueSource(ints = {1000, 1001})
    void acceptsEveryValidRowWithoutTruncation(int count) throws Exception {
        var expected = new ArrayList<ExpectedRow>();
        for (int i = 1; i <= count; i++) {
            expected.add(new ExpectedRow("员工" + i, "p" + i + "@b.c", "", true));
        }
        assertSaved(validCsv(count), count, expected);
    }

    @Test
    void allInvalidRowsAreSavedWithEveryErrorInOrder() throws Exception {
        assertSaved((HEADER + ",, \n ,bad,运营\n李四, ,测试\n").getBytes(UTF_8), 0, List.of(
                new ExpectedRow("", "", "", false, "姓名不能为空", "邮箱不能为空"),
                new ExpectedRow("", "bad", "运营", false, "姓名不能为空", "邮箱格式错误"),
                new ExpectedRow("李四", "", "测试", false, "邮箱不能为空")));
    }

    static Stream<Arguments> invalidUploads() {
        byte[] badEncoding = (HEADER + "甲,a@b.c,\r\n?").getBytes(UTF_8);
        badEncoding[badEncoding.length - 1] = (byte) 0xff;
        return Stream.of(
                Arguments.of(new byte[0], "EMPTY_FILE", null),
                Arguments.of("\uFEFF\u00a0\n\t".getBytes(UTF_8), "EMPTY_FILE", null),
                Arguments.of(badEncoding, "INVALID_ENCODING", 3),
                Arguments.of("\nname,email".getBytes(UTF_8), "MISSING_HEADER", 2),
                Arguments.of("name,email,email".getBytes(UTF_8), "DUPLICATE_HEADER", 1),
                Arguments.of("name,email,department,id".getBytes(UTF_8), "UNEXPECTED_HEADER", 1),
                Arguments.of((HEADER + "\"张\n三\",a@b.c,\n  \n李四,d@e.f").getBytes(UTF_8),
                        "COLUMN_COUNT_MISMATCH", 5),
                Arguments.of((HEADER + "甲,a@b.c,\n\"未闭合\n跨行").getBytes(UTF_8), "CSV_PARSE_ERROR", 3));
    }

    @ParameterizedTest
    @MethodSource("invalidUploads")
    void rejectsEntireFileAndKeepsExistingHistory(byte[] input, String code, Integer line) throws Exception {
        upload(validCsv(1)).andExpect(status().isCreated());
        var tasks = db.queryForList("SELECT * FROM validation_task");
        var rows = db.queryForList("SELECT * FROM validation_record");
        var response = upload(input)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").isNotEmpty());
        if (line == null) {
            response.andExpect(jsonPath("$.lineNumber").doesNotExist());
        } else {
            response.andExpect(jsonPath("$.lineNumber").value(line));
        }
        assertThat(db.queryForList("SELECT * FROM validation_task")).isEqualTo(tasks);
        assertThat(db.queryForList("SELECT * FROM validation_record")).isEqualTo(rows);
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
        assertSaved(HEADER.getBytes(UTF_8), 0, List.of());
    }

    @Test
    void repeatedUploadsDoNotShareEmailsOrReplaceHistory() throws Exception {
        for (int i = 0; i < 2; i++) {
            upload((HEADER + "张三,a@b.c,").getBytes(UTF_8)).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.validCount").value(1));
        }
        assertCounts(2, 2);
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 501})
    void failedInsertRollsBackAllBatchesAndKeepsPreviousUpload(int failureRow) throws Exception {
        upload((HEADER + "原记录,a@b.c,").getBytes(UTF_8)).andExpect(status().isCreated());
        var tasks = db.queryForList("SELECT * FROM validation_task");
        var rows = db.queryForList("SELECT * FROM validation_record");
        db.execute("""
                CREATE TRIGGER fail_insert BEFORE INSERT ON validation_record
                WHEN NEW.record_no = %d
                  AND (SELECT count(*) FROM validation_record WHERE task_id = NEW.task_id) = %d
                BEGIN SELECT RAISE(ABORT, 'forced insert failure'); END
                """.formatted(failureRow, failureRow - 1));
        byte[] input = validCsv(failureRow);
        upload(input)
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("STORAGE_ERROR"))
                .andExpect(jsonPath("$.message").isNotEmpty());
        assertThat(db.queryForList("SELECT * FROM validation_task")).isEqualTo(tasks);
        assertThat(db.queryForList("SELECT * FROM validation_record")).isEqualTo(rows);

        db.execute("DROP TRIGGER fail_insert");
        upload(input).andExpect(status().isCreated()).andExpect(jsonPath("$.validCount").value(failureRow));
        assertCounts(2, failureRow + 1);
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

    private byte[] validCsv(int count) {
        var csv = new StringBuilder(HEADER);
        for (int i = 1; i <= count; i++) {
            csv.append("员工").append(i).append(",p").append(i).append("@b.c,\n");
        }
        return csv.toString().getBytes(UTF_8);
    }

    private record ExpectedRow(String name, String email, String department, boolean valid, String... errors) {}

    private void assertSaved(byte[] input, int validCount, List<ExpectedRow> expected) throws Exception {
        int total = expected.size();
        var response = upload(input).andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("sample.csv"))
                .andExpect(jsonPath("$.totalCount").value(total))
                .andExpect(jsonPath("$.validCount").value(validCount))
                .andExpect(jsonPath("$.invalidCount").value(total - validCount))
                .andExpect(jsonPath("$.records").isArray())
                .andReturn().getResponse();
        var task = json.readTree(response.getContentAsByteArray());
        long id = task.get("id").asLong();
        long uploadedAt = Instant.parse(task.get("uploadedAt").asString()).toEpochMilli();
        assertThat(id).isPositive();
        assertCounts(1, total);
        assertThat(db.queryForObject("""
                SELECT count(*) FROM validation_task
                WHERE id=? AND file_name='sample.csv' AND uploaded_at=?
                  AND total_count=? AND valid_count=? AND invalid_count=?
                """, Integer.class, id, uploadedAt, total, validCount, total - validCount)).isEqualTo(1);

        var rows = task.get("records");
        assertThat(rows.size()).isEqualTo(total);
        var saved = db.queryForList("SELECT * FROM validation_record ORDER BY record_no");
        for (int i = 0; i < total; i++) {
            var row = expected.get(i);
            var fields = Map.of("recordNo", i + 1, "name", row.name(), "email", row.email(),
                    "department", row.department(), "valid", row.valid(), "errors", row.errors());
            assertThat(rows.get(i)).as("响应第 %d 条", i + 1).isEqualTo(json.valueToTree(fields));
            var record = saved.get(i);
            assertThat(((Number) record.get("task_id")).longValue()).isEqualTo(id);
            assertThat(((Number) record.get("record_no")).intValue()).isEqualTo(i + 1);
            assertThat(record).as("入库第 %d 条", i + 1).containsEntry("name", row.name())
                    .containsEntry("email", row.email()).containsEntry("department", row.department());
            assertThat(json.readTree((String) record.get("errors"))).as("第 %d 条错误", i + 1)
                    .isEqualTo(json.valueToTree(row.errors()));
        }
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
