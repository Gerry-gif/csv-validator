package com.example.csvvalidator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

@Component
class CsvValidator {
    private static final CSVFormat FORMAT = CSVFormat.RFC4180.builder().setIgnoreSurroundingSpaces(true).get();
    private static final List<String> REQUIRED = List.of("name", "email", "department");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    List<ValidationRecord> validate(byte[] input) {
        String text = decode(input);
        var records = new ArrayList<ValidationRecord>();
        var seen = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Columns columns = null;
        long nextLine = 1;
        try (var parser = CSVParser.parse(text, FORMAT)) {
            for (CSVRecord row : parser) {
                long line = nextLine;
                nextLine = parser.getCurrentLineNumber() + 1;
                if (row.size() == 1 && isBlankLine(text, (int) row.getCharacterPosition())) {
                    continue;
                }
                if (columns == null) {
                    columns = readHeader(row, line);
                } else if (row.size() != REQUIRED.size()) {
                    throw new CsvFormatException("COLUMN_COUNT_MISMATCH",
                            "第 %d 行应为 3 列，实际为 %d 列。请检查分隔符和引号。".formatted(line, row.size()), line);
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
        var bytes = ByteBuffer.wrap(input);
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(bytes).toString();
            return text.startsWith("\uFEFF") ? text.substring(1) : text;
        } catch (CharacterCodingException e) {
            // 解码器停在第一个非法字节。只在出错时统计此前的物理换行，CRLF 算一次。
            long line = 1;
            for (int i = 0; i < bytes.position(); i++) {
                if (input[i] == '\r' || (input[i] == '\n' && (i == 0 || input[i - 1] != '\r'))) {
                    line++;
                }
            }
            throw new CsvFormatException("INVALID_ENCODING",
                    "第 %d 行含有无效的 UTF-8 字节，请将文件另存为 UTF-8 后重试。".formatted(line), line);
        }
    }

    // 仅跳过原文中的独立空白行，带前导空格的 "" 仍然是一个字段。
    private static boolean isBlankLine(String text, int start) {
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\r' || c == '\n') {
                break;
            }
            if (!isWhitespace(c)) {
                return false;
            }
        }
        return true;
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
        String prefix = "第 %d 行表头".formatted(line);
        var unique = new HashSet<String>();
        for (int i = 0; i < names.size(); i++) {
            if (!unique.add(names.get(i))) {
                throw new CsvFormatException("DUPLICATE_HEADER", prefix + "第 " + (i + 1) + " 列的名称重复。", line);
            }
        }
        var missing = REQUIRED.stream().filter(name -> !unique.contains(name)).toList();
        if (!missing.isEmpty()) {
            throw new CsvFormatException("MISSING_HEADER", prefix + "缺少必需列 " + String.join("、", missing)
                    + "，请注意大小写。", line);
        }
        if (names.size() != REQUIRED.size()) {
            throw new CsvFormatException("UNEXPECTED_HEADER", prefix + "只允许 name、email 和 department 三列。", line);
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
        if (errors.isEmpty() && !seen.add(email)) {
            errors.add("邮箱重复");
        }
        return new ValidationRecord(number, name, email, department, errors);
    }
}
