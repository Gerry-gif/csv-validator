package com.example.csvvalidator;

class CsvFormatException extends RuntimeException {
    final String code;
    final Long lineNumber;

    CsvFormatException(String code, String message, Long lineNumber) {
        super(message);
        this.code = code;
        this.lineNumber = lineNumber;
    }
}
