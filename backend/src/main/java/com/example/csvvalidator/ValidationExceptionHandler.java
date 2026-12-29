package com.example.csvvalidator;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.io.IOException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.sqlite.SQLiteException;
import static org.sqlite.SQLiteErrorCode.SQLITE_BUSY;
import static org.sqlite.SQLiteErrorCode.SQLITE_LOCKED;

@RestControllerAdvice
class ValidationExceptionHandler {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Error(String code, String message, Long lineNumber) {}

    @ExceptionHandler
    ResponseEntity<Error> invalidCsv(CsvFormatException e) {
        int status = switch (e.code) {
            case "MULTIPLE_FILES", "INVALID_FILE_TYPE", "INVALID_EXPORT_TYPE" -> 400;
            default -> 422;
        };
        return ResponseEntity.status(status).body(new Error(e.code, e.getMessage(), e.lineNumber));
    }

    @ExceptionHandler(EmptyResultDataAccessException.class)
    ResponseEntity<Error> missingTask() {
        return ResponseEntity.status(404).body(new Error("TASK_NOT_FOUND", "未找到对应的校验记录。", null));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Error> invalidTaskId() {
        return ResponseEntity.badRequest().body(new Error("INVALID_TASK_ID", "任务编号无效。", null));
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    ResponseEntity<Error> missingFile() {
        return ResponseEntity.badRequest().body(new Error("FILE_REQUIRED", "请选择需要上传的 CSV 文件。", null));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Error> tooLarge() {
        return ResponseEntity.status(413).body(new Error("FILE_TOO_LARGE", "文件超过服务允许的上传大小。", null));
    }

    @ExceptionHandler({IOException.class, MultipartException.class})
    ResponseEntity<Error> unreadableFile() {
        return ResponseEntity.badRequest().body(new Error("FILE_READ_ERROR", "文件读取失败，请重新选择文件。", null));
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ResponseEntity<Error> storageFailure(RuntimeException e) {
        if (NestedExceptionUtils.getMostSpecificCause(e) instanceof SQLiteException sqlite
                && (sqlite.getResultCode() == SQLITE_BUSY || sqlite.getResultCode() == SQLITE_LOCKED)) {
            return ResponseEntity.status(503).body(new Error("DATABASE_BUSY", "数据库繁忙，请稍后重试。", null));
        }
        return ResponseEntity.internalServerError().body(new Error("STORAGE_ERROR", "无法读写校验记录，请检查数据库。", null));
    }
}
