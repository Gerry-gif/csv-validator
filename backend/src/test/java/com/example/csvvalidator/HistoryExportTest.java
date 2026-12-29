package com.example.csvvalidator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class HistoryExportTest {
    private static final String API = "/api/validations";
    private static final String VALID_HEADER = "name,email,department\r\n";
    private static final String INVALID_HEADER = "name,email,department,record_no,errors\r\n";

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
    void historyContainsOnlySummariesAndDetailMatchesTheUpload() throws Exception {
        mvc.perform(get(API)).andExpect(status().isOk()).andExpect(content().string("[]"));
        var task = upload(Files.readString(Path.of("../samples/sample.csv")));
        long id = task.get("id").asLong();
        mvc.perform(get(API)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value((int) id))
                .andExpect(jsonPath("$[0].fileName").value("名单.csv"))
                .andExpect(jsonPath("$[0].uploadedAt").value(task.get("uploadedAt").asString()))
                .andExpect(jsonPath("$[0].totalCount").value(6))
                .andExpect(jsonPath("$[0].validCount").value(3))
                .andExpect(jsonPath("$[0].invalidCount").value(3))
                .andExpect(jsonPath("$[0].records").doesNotHaveJsonPath());
        upload(VALID_HEADER);
        var detail = mvc.perform(get(API + "/{id}", id)).andExpect(status().isOk())
                .andReturn().getResponse();
        assertThat(json.readTree(detail.getContentAsByteArray())).isEqualTo(task);
    }

    @Test
    void historySortsByTimeThenIdDescending() throws Exception {
        for (int i = 0; i < 3; i++) {
            upload(VALID_HEADER);
        }
        // 最新任务不一定拥有最大 ID，时间相同再按 ID 排序。
        db.update("UPDATE validation_task SET uploaded_at = CASE WHEN id = 3 THEN 1000 ELSE 2000 END");
        mvc.perform(get(API)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(2))
                .andExpect(jsonPath("$[1].id").value(1))
                .andExpect(jsonPath("$[2].id").value(3));
    }

    @Test
    void exportsSampleInOriginalOrderWithCleanFieldsAndOriginalNumbers() throws Exception {
        long id = upload(Files.readString(Path.of("../samples/sample.csv"))).get("id").asLong();
        upload(VALID_HEADER);
        assertThat(export(id, "valid.csv")).isEqualTo(VALID_HEADER
                + "张三,zhangsan@example.com,研发\r\n李四,lisi@example.com,测试\r\n"
                + "\"孙七,实习\",sunqi@example.com,研发\r\n");
        assertThat(records(export(id, "invalid.csv"))).containsExactly(
                List.of("name", "email", "department", "record_no", "errors"),
                List.of("王五", "ZHANGSAN@example.com", "运营", "3", "邮箱重复"),
                List.of("", "empty@example.com", "研发", "4", "姓名不能为空"),
                List.of("赵六", "invalid-email", "财务", "5", "邮箱格式错误"));
    }

    @Test
    void exportsPreserveQuotesNewlinesFormulaTextAndAllErrors() throws Exception {
        long id = upload("email,department,name\n A@b.c , =1+1 ,\"孙\"\"七,\n实习\"\n\nbad,测试, \n")
                .get("id").asLong();
        assertThat(records(export(id, "valid.csv"))).containsExactly(
                List.of("name", "email", "department"), List.of("孙\"七,\n实习", "A@b.c", "=1+1"));
        assertThat(records(export(id, "invalid.csv"))).containsExactly(
                List.of("name", "email", "department", "record_no", "errors"),
                List.of("", "bad", "测试", "2", "姓名不能为空；邮箱格式错误"));
    }

    @Test
    void emptyCategoriesStillDownloadHeaders() throws Exception {
        long empty = upload(VALID_HEADER).get("id").asLong();
        assertThat(export(empty, "valid.csv")).isEqualTo(VALID_HEADER);
        assertThat(export(empty, "invalid.csv")).isEqualTo(INVALID_HEADER);
        long valid = upload(VALID_HEADER + "甲,a@b.c,").get("id").asLong();
        long invalid = upload(VALID_HEADER + ",,").get("id").asLong();
        assertThat(export(valid, "invalid.csv")).isEqualTo(INVALID_HEADER);
        assertThat(export(invalid, "valid.csv")).isEqualTo(VALID_HEADER);
    }

    @Test
    void rejectsMissingTasksAndUnknownExportNames() throws Exception {
        for (String path : List.of("/999", "/999/exports/valid.csv")) {
            mvc.perform(get(API + path)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"))
                    .andExpect(jsonPath("$.message").isNotEmpty());
        }
        long id = upload(VALID_HEADER).get("id").asLong();
        mvc.perform(get(API + "/{id}/exports/all.csv", id)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_EXPORT_TYPE"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    private JsonNode upload(String csv) throws Exception {
        var file = new MockMultipartFile("file", "名单.csv", "text/csv", csv.getBytes(UTF_8));
        var response = mvc.perform(multipart(API).file(file)).andExpect(status().isCreated())
                .andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private String export(long id, String filename) throws Exception {
        var response = mvc.perform(get(API + "/{id}/exports/{filename}", id, filename))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn().getResponse();
        var disposition = ContentDisposition.parse(response.getHeader("Content-Disposition"));
        assertThat(disposition.isAttachment()).isTrue();
        assertThat(disposition.getFilename()).isEqualTo(filename);
        assertThat(MediaType.parseMediaType(response.getContentType()).getCharset()).isEqualTo(UTF_8);
        String csv = new String(response.getContentAsByteArray(), UTF_8);
        assertThat(csv).startsWith("\uFEFF").endsWith("\r\n");
        return csv.substring(1);
    }

    private List<List<String>> records(String csv) throws IOException {
        try (var parser = CSVParser.parse(csv, CSVFormat.RFC4180)) {
            return parser.stream().map(row -> row.toList()).toList();
        }
    }
}
