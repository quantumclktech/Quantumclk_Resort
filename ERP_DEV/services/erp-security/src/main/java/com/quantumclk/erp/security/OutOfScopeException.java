package com.quantumclk.erp.security;

/**
 * A record lies outside the caller's property, departments or own records (2.2-R3, D-422). Each service maps it to its
 * ordinary 404 "not found" answer, so a caller cannot learn that the record exists (2.2-rbac-PLAN §6).
 */
public class OutOfScopeException extends RuntimeException {

    public OutOfScopeException() {
        super("outside the caller's scope");
    }
}
