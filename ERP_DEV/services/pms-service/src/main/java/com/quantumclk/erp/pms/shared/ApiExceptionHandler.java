package com.quantumclk.erp.pms.shared;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.Map;

/** Errors in the shared ApiError shape (code, message, status, correlationId, timestamp, fields; api.md §1). */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> api(ApiException e) {
        return ResponseEntity.status(e.status).body(new ApiError(e.code, e.getMessage(), e.status.value(),
                CorrelationIdFilter.current(), Instant.now(), e.fields));
    }

    /** A record outside the caller's scope answers like a missing one, so its existence is not leaked (2.2-R3). */
    @ExceptionHandler(com.quantumclk.erp.security.OutOfScopeException.class)
    ResponseEntity<Void> outOfScope(com.quantumclk.erp.security.OutOfScopeException e) {
        return ResponseEntity.notFound().build();
    }

    /** Broken JSON, a wrong value type, a missing header (e.g. Idempotency-Key) or a malformed id. */
    @ExceptionHandler({HttpMessageNotReadableException.class, MissingRequestHeaderException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiError> unreadable(Exception e) {
        String message = e instanceof MissingRequestHeaderException m ? "Header " + m.getHeaderName() + " is required." : "The request could not be read.";
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiError("VALIDATION_FAILED", message, 400,
                CorrelationIdFilter.current(), Instant.now(), Map.of()));
    }
}
