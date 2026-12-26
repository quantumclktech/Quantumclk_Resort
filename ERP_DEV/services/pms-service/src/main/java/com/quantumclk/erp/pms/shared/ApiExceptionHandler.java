package com.quantumclk.erp.pms.shared;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.Map;

/** Errors in the shared ApiError shape (code, message, status, correlationId, timestamp, fields; api.md §1). */
@RestControllerAdvice
public class ApiExceptionHandler {

    /** A record outside the caller's scope answers like a missing one, so its existence is not leaked (2.2-R3). */
    @ExceptionHandler(com.quantumclk.erp.security.OutOfScopeException.class)
    ResponseEntity<Void> outOfScope(com.quantumclk.erp.security.OutOfScopeException e) {
        return ResponseEntity.notFound().build();
    }

    /** Broken JSON or a wrong value type. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiError> unreadable(HttpMessageNotReadableException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiError("VALIDATION_FAILED",
                "The request could not be read.", 400, CorrelationIdFilter.current(), Instant.now(), Map.of()));
    }
}
