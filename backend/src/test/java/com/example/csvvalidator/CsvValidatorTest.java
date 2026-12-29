package com.example.csvvalidator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CsvValidatorTest {
    private static final String HEADER = "name,email,department\n";
    private final CsvValidator validator = new CsvValidator();

    @Test
    void sampleMatchesEveryExpectedRow() throws IOException {
        var records = validator.validate(Files.readAllBytes(Path.of("../samples/sample.csv")));
        assertThat(records).containsExactly(
                new ValidationRecord(1, "张三", "zhangsan@example.com", "研发", List.of()),
                new ValidationRecord(2, "李四", "lisi@example.com", "测试", List.of()),
                new ValidationRecord(3, "王五", "ZHANGSAN@example.com", "运营", List.of("邮箱重复")),
                new ValidationRecord(4, "", "empty@example.com", "研发", List.of("姓名不能为空")),
                new ValidationRecord(5, "赵六", "invalid-email", "财务", List.of("邮箱格式错误")),
                new ValidationRecord(6, "孙七,实习", "sunqi@example.com", "研发", List.of()));
        assertThat(records).filteredOn(ValidationRecord::valid)
                .extracting(ValidationRecord::recordNo).containsExactly(1, 2, 6);
    }

    @ParameterizedTest
    @CsvSource({
            "'', '', 姓名不能为空；邮箱不能为空",
            "'', bad, 姓名不能为空；邮箱格式错误",
            "张三, '', 邮箱不能为空",
            "张三, a@bxc, 邮箱格式错误",
            "张三, 'a b@c.d', 邮箱格式错误",
            "张三, 'a\tb@c.d', 邮箱格式错误",
            "张三, a@@b.c, 邮箱格式错误",
            "张三, a@b.c, ''"
    })
    void checksRequiredFieldsBeforeEmailFormat(String name, String email, String expected) {
        var row = parse(HEADER + name + "," + email + ",").getFirst();
        assertThat(String.join("；", row.errors())).isEqualTo(expected);
        assertThat(row.valid()).isEqualTo(expected.isEmpty());
    }

    @Test
    void onlyValidRowsReserveAnEmailAndOnlyForThisUpload() {
        String data = HEADER + "  ,A@B.c,研发\n 李四 ,\ta@b.c  ,  \n张三,A@B.C,\n,A@b.c,";
        var rows = parse(data);
        assertThat(rows).extracting(ValidationRecord::errors).containsExactly(
                List.of("姓名不能为空"), List.of(), List.of("邮箱重复"), List.of("姓名不能为空"));
        assertThat(rows.get(1)).isEqualTo(new ValidationRecord(2, "李四", "a@b.c", "", List.of()));
        assertThat(parse(HEADER + "张三,A@B.C,").getFirst().valid()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\u00A0", "\u2007", "\u202F"})
    void unicodeWhitespaceDoesNotReserveAnEmail(String space) {
        var rows = parse(HEADER + space + ",a@b.c,\n李四,a@b.c,\n张三," + space + ",\n王五,A@B.C,");
        assertThat(rows).containsExactly(
                new ValidationRecord(1, "", "a@b.c", "", List.of("姓名不能为空")),
                new ValidationRecord(2, "李四", "a@b.c", "", List.of()),
                new ValidationRecord(3, "张三", "", "", List.of("邮箱不能为空")),
                new ValidationRecord(4, "王五", "A@B.C", "", List.of("邮箱重复")));
        assertThat(rows).extracting(ValidationRecord::valid).containsExactly(false, true, false, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\u00A0", "\u2007", "\u202F"})
    void trimsUnicodeWhitespaceFromHeadersAndFieldsAndSkipsOnlyBlankLines(String space) {
        String data = ("%1$s\n%1$sname,email%1$s,%1$sdepartment%1$s\n"
                + "%1$s李%1$s四%1$s,%1$sa@b.c%1$s,%1$s研发%1$s\n"
                + " \t%1$s\n,,%1$s\n\"王\n%1$s\n五\",x@y.z,").formatted(space);
        assertThat(parse(data)).containsExactly(
                new ValidationRecord(1, "李" + space + "四", "a@b.c", "研发", List.of()),
                new ValidationRecord(2, "", "", "", List.of("姓名不能为空", "邮箱不能为空")),
                new ValidationRecord(3, "王\n" + space + "\n五", "x@y.z", "", List.of()));
    }

    @Test
    void readsBomReorderedHeaderQuotedMultilineAndEmptyFields() {
        String data = "\uFEFF\r\n  \t\r\n email , department , name \r\n"
                + "  \r\na@b.c,  研发 ,\"孙\"\"七\n\n实习\"\r\n\t\r\n,, \r\n";
        assertThat(parse(data)).containsExactly(
                new ValidationRecord(1, "孙\"七\n\n实习", "a@b.c", "研发", List.of()),
                new ValidationRecord(2, "", "", "", List.of("姓名不能为空", "邮箱不能为空")));
    }

    @Test
    void headerOnlyIsSuccessful() {
        assertThat(parse(HEADER + "  \n")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " \n\t", "name,email", "Name,email,department",
            "name,email,email", "name,email,department,other", HEADER + "张三,a@b.c",
            HEADER + "张三,a@b.c,,", HEADER + "\"\"", HEADER + "\"未闭合,a@b.c,研发"})
    void rejectsMalformedFiles(String input) {
        assertThatThrownBy(() -> parse(input)).isInstanceOf(CsvFormatException.class);
    }

    @Test
    void rejectsInvalidUtf8InsteadOfReplacingBytes() {
        assertThatThrownBy(() -> validator.validate(new byte[]{(byte) 0xff}))
                .isInstanceOf(CsvFormatException.class).hasMessageContaining("UTF-8");
    }

    private List<ValidationRecord> parse(String csv) {
        return validator.validate(csv.getBytes(UTF_8));
    }
}
