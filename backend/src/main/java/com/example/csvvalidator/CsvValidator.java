package com.example.csvvalidator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

@Component
class CsvValidator {
    private static final List<String> REQUIRED = List.of("name", "email", "department");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    List<ValidationRecord> validate(byte[] input) {
        String text = decode(input);
        var records = new ArrayList<ValidationRecord>();
        var seen = new HashSet<String>();
        Columns columns = null;
        long nextLine = 1;
        try (var parser = CSVParser.parse(text, CSVFormat.RFC4180)) {
            for (CSVRecord row : parser) {
                long line = nextLine;
                nextLine = parser.getCurrentLineNumber() + 1;
                // 单个被引号包裹的空字段也是一列，不能视为空白物理行。
                if (row.size() == 1 && stripWhitespace(row.get(0)).isEmpty()
                        && !text.startsWith("\"", (int) row.getCharacterPosition())) {
                    continue;
                }
                if (columns == null) {
                    columns = readHeader(row, line);
                } else if (row.size() != REQUIRED.size()) {
                    throw new CsvFormatException("COLUMN_COUNT_MISMATCH",
                            "第 %d 行应为 3 列，实际为 %d 列。".formatted(line, row.size()), line);
                } else {
                    records.add(validateRow(row, columns, records.size() + 1, seen));
                }
            }
        } catch (IOException | UncheckedIOException e) {
            throw new CsvFormatException("CSV_PARSE_ERROR",
                    "第 %d 行开始的记录无法解析，请检查引号和分隔符。".formatted(nextLine), nextLine);
        }
        if (columns == null) {
            throw new CsvFormatException("EMPTY_FILE", "文件为空，请检查表头及数据。", null);
        }
        return List.copyOf(records);
    }

    private String decode(byte[] input) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(input)).toString();
            return text.startsWith("\uFEFF") ? text.substring(1) : text;
        } catch (CharacterCodingException e) {
            throw new CsvFormatException("INVALID_ENCODING", "文件编码错误，请使用 UTF-8 编码。", null);
        }
    }

    private static boolean isWhitespace(char c) {
        // 保留 Java 原有空白范围，补齐不换行空格和 Unicode NEXT LINE。
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\u0085';
    }

    private static String stripWhitespace(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isWhitespace(text.charAt(start))) {
            start++;
        }
        while (end > start && isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private record Columns(int name, int email, int department) {}

    private Columns readHeader(CSVRecord row, long line) {
        var names = row.stream().map(CsvValidator::stripWhitespace).toList();
        if (new HashSet<>(names).size() != names.size()) {
            throw new CsvFormatException("DUPLICATE_HEADER", "表头中存在重复列，请检查列名。", line);
        }
        for (String required : REQUIRED) {
            if (!names.contains(required)) {
                throw new CsvFormatException("MISSING_HEADER", "表头缺少必需列 " + required + "。", line);
            }
        }
        if (names.size() != REQUIRED.size()) {
            throw new CsvFormatException("UNEXPECTED_HEADER", "表头只允许 name、email 和 department 三列。", line);
        }
        return new Columns(names.indexOf("name"), names.indexOf("email"), names.indexOf("department"));
    }

    private ValidationRecord validateRow(CSVRecord row, Columns columns, int number, Set<String> seen) {
        String name = stripWhitespace(row.get(columns.name()));
        String email = stripWhitespace(row.get(columns.email()));
        String department = stripWhitespace(row.get(columns.department()));
        var errors = new ArrayList<String>();
        if (name.isEmpty()) {
            errors.add("姓名不能为空");
        }
        if (email.isEmpty()) {
            errors.add("邮箱不能为空");
        } else if (!EMAIL.matcher(email).matches()) {
            errors.add("邮箱格式错误");
        }
        if (errors.isEmpty() && !seen.add(email.toLowerCase(Locale.ROOT))) {
            errors.add("邮箱重复");
        }
        return new ValidationRecord(number, name, email, department, errors);
    }
}
