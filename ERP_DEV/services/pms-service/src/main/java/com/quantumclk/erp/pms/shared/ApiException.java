package com.quantumclk.erp.pms.shared;

import org.springframework.http.HttpStatus;

import java.util.Map;

/** An expected refusal with its HTTP status, error code and optional per-field reasons (api.md §1 ApiError). */
public class ApiException extends RuntimeException {
    public final HttpStatus status;
    public final String code;
    public final Map<String, String> fields;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, Map.of());
    }

    public ApiException(HttpStatus status, String code, String message, Map<String, String> fields) {
        super(message);
        this.status = status;
        this.code = code;
        this.fields = Map.copyOf(fields);
    }

    public static ApiException notFound(String what) {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found.");
    }

    public static ApiException invalid(Map<String, String> fields) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Please check the highlighted fields.", fields);
    }
}
