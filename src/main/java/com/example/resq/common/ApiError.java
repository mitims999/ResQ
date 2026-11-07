package com.example.resq.common;

import java.time.Instant;
import java.util.List;

/** Public error contract; contains no stack trace, rejected value, or request body. */
public record ApiError(Instant timestamp, int status, String code, String message,
                       List<FieldViolation> errors) {

    public ApiError {
        errors = List.copyOf(errors);
    }

    public record FieldViolation(String field, String message) {
    }
}
