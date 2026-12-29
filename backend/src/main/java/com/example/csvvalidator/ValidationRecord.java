package com.example.csvvalidator;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

record ValidationRecord(int recordNo, String name, String email, String department, List<String> errors) {
    ValidationRecord {
        errors = List.copyOf(errors);
    }

    @JsonProperty
    public boolean valid() {
        return errors.isEmpty();
    }
}
