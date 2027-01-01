package com.example.resq.common;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import com.example.resq.execution.ReportPayload;
import com.example.resq.job.JobType;
import com.example.resq.job.JobExceptions;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.databind.exc.InvalidFormatException;

/** Maps MVC failures to a safe JSON contract, preserving framework statuses and headers. */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<ApiError.FieldViolation> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new ApiError.FieldViolation(error.getField(), error.getDefaultMessage()))
                .sorted(Comparator.comparing(ApiError.FieldViolation::field))
                .toList();
        return response(HttpStatus.BAD_REQUEST, headers, "VALIDATION_FAILED", "Request validation failed", errors);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof ReportPayload.InvalidPayloadException invalid) {
                return response(HttpStatus.BAD_REQUEST, headers, "VALIDATION_FAILED", "Request validation failed",
                        List.of(new ApiError.FieldViolation("payload." + invalid.field(), invalid.getMessage())));
            }
            if (cause instanceof InvalidFormatException invalid) {
                if (invalid.getTargetType() == JobType.class) {
                    return response(HttpStatus.BAD_REQUEST, headers, "VALIDATION_FAILED", "Request validation failed",
                            List.of(new ApiError.FieldViolation("jobType", "Supported jobType: GENERATE_REPORT")));
                }
                if (invalid.getTargetType() == ReportPayload.SimulationMode.class) {
                    return response(HttpStatus.BAD_REQUEST, headers, "VALIDATION_FAILED", "Request validation failed",
                            List.of(new ApiError.FieldViolation("payload.simulateFailure",
                                    "simulateFailure must be NONE, TRANSIENT, or PERMANENT")));
                }
            }
        }
        return response(HttpStatus.BAD_REQUEST, headers, "INVALID_JSON",
                "Request body must be valid JSON with the expected field types", List.of());
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        HttpStatus knownStatus = HttpStatus.resolve(status.value());
        String message = knownStatus == null ? "Request failed" : knownStatus.getReasonPhrase();
        return response(status, headers, "HTTP_" + status.value(), message, List.of());
    }

    @ExceptionHandler(JobExceptions.InvalidRequest.class)
    public ResponseEntity<Object> handleInvalidJob(JobExceptions.InvalidRequest ex) {
        return response(HttpStatus.BAD_REQUEST, HttpHeaders.EMPTY, "VALIDATION_FAILED", ex.getMessage(), List.of());
    }

    @ExceptionHandler(JobExceptions.NotFound.class)
    public ResponseEntity<Object> handleMissingJob(JobExceptions.NotFound ex) {
        return response(HttpStatus.NOT_FOUND, HttpHeaders.EMPTY, "JOB_NOT_FOUND", ex.getMessage(), List.of());
    }

    @ExceptionHandler(JobExceptions.Conflict.class)
    public ResponseEntity<Object> handleKeyConflict(JobExceptions.Conflict ex) {
        return response(HttpStatus.CONFLICT, HttpHeaders.EMPTY, "IDEMPOTENCY_KEY_CONFLICT", ex.getMessage(), List.of());
    }

    @ExceptionHandler(JobExceptions.Unavailable.class)
    public ResponseEntity<Object> handleStorageUnavailable(JobExceptions.Unavailable ex) {
        return response(HttpStatus.SERVICE_UNAVAILABLE, HttpHeaders.EMPTY, "SERVICE_UNAVAILABLE", ex.getMessage(), List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception ex) {
        // Arbitrary exception messages may contain secrets; never return them to callers.
        return response(HttpStatus.INTERNAL_SERVER_ERROR, HttpHeaders.EMPTY, "INTERNAL_ERROR",
                "An unexpected error occurred", List.of());
    }

    private ResponseEntity<Object> response(HttpStatusCode status, HttpHeaders headers, String code,
            String message, List<ApiError.FieldViolation> errors) {
        return new ResponseEntity<>(new ApiError(Instant.now(), status.value(), code, message, errors), headers, status);
    }
}
