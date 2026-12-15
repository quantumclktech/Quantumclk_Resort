package com.quantumclk.erp.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an endpoint that is open without a token. Every other endpoint needs {@code @PreAuthorize} (D-230, D-421);
 * the endpoint rules fail the build otherwise. Public endpoints are listed in docs/02-architecture/AUTHENTICATION.md.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.TYPE})
public @interface PublicEndpoint {
    /** Why this endpoint may be called anonymously, and what protects it instead (e.g. a rate limit). */
    String reason();
}
