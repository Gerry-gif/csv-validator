package com.example.csvvalidator;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@RestController
@RequestMapping("/api/validations")
class ValidationController {
    private final ValidationService service;

    ValidationController(ValidationService service) {
        this.service = service;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    List<ValidationSummary> history() {
        return service.history();
    }

    @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    ValidationResult detail(@PathVariable long id) {
        return service.detail(id);
    }

    @GetMapping("/{id}/exports/{filename}")
    ResponseEntity<byte[]> export(@PathVariable long id, @PathVariable String filename) {
        boolean valid = switch (filename) {
            case "valid.csv" -> true;
            case "invalid.csv" -> false;
            default -> throw new CsvFormatException("INVALID_EXPORT_TYPE", "只支持下载 valid.csv 或 invalid.csv。", null);
        };
        var attachment = ContentDisposition.attachment().filename(filename).build();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment.toString())
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(CsvExporter.render(service.detail(id).records(), valid));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ValidationResult upload(@RequestParam MultiValueMap<String, MultipartFile> files)
            throws IOException, MissingServletRequestPartException {
        if (files.values().stream().mapToInt(List::size).sum() > 1) {
            throw new CsvFormatException("MULTIPLE_FILES", "请一次上传一个 CSV 文件。", null);
        }
        MultipartFile file = files.getFirst("file");
        if (file == null) {
            throw new MissingServletRequestPartException("file");
        }
        String original = Objects.toString(file.getOriginalFilename(), "");
        String name = StringUtils.getFilename(original.replace('\\', '/'));
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw new CsvFormatException("INVALID_FILE_TYPE", "请选择 CSV 格式的文件。", null);
        }
        return service.validate(name, file.getBytes());
    }
}
