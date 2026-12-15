package com.quantumclk.erp.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

/**
 * The 401 and 403 answers of servlet services (docs/02-architecture/api.md §1). The body object comes from the service
 * ({@link ErrorBody}), so each keeps its own {@code ApiError} and correlation id and the JSON does not change.
 */
public final class SecurityErrors {

    public static final String AUTH_REQUIRED = "AUTH_REQUIRED";
    public static final String AUTH_REQUIRED_MESSAGE = "Sign in again.";
    public static final String FORBIDDEN = "FORBIDDEN";
    public static final String FORBIDDEN_MESSAGE = "You do not have permission to do this.";

    /** Builds the service's error body, e.g. {@code (c, m, s) -> ApiError.of(c, m, s, CorrelationIdFilter.current())}. */
    @FunctionalInterface
    public interface ErrorBody {
        Object of(String code, String message, int status);
    }

    private SecurityErrors() { }

    public static AuthenticationEntryPoint unauthorized(JsonMapper json, ErrorBody body) {
        return (req, res, e) -> write(res, json, body, 401, AUTH_REQUIRED, AUTH_REQUIRED_MESSAGE);
    }

    public static AccessDeniedHandler forbidden(JsonMapper json, ErrorBody body) {
        return (req, res, e) -> write(res, json, body, 403, FORBIDDEN, FORBIDDEN_MESSAGE);
    }

    public static void write(HttpServletResponse res, JsonMapper json, ErrorBody body, int status, String code, String message)
            throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        json.writeValue(res.getOutputStream(), body.of(code, message, status));
    }
}
