package com.quantumclk.erp.security;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Who may see which records, read only from the validated access token (2.2-R3 plan §3.3, D-422, ADR-007 §1):
 * the property code, the department codes and the subject ("own records"). Never built from the request (path, query,
 * body or header): a caller cannot widen their own scope. Missing or malformed claims give an empty scope that matches
 * nothing (D-424). The {@code require...} checks throw {@link OutOfScopeException}, which services answer with 404.
 */
public record Scope(String subject, String property, Set<String> departments) {

    public Scope {
        departments = departments == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(departments));
    }

    public static Scope of(Jwt jwt) {
        Object p = jwt.getClaims().get(TokenRules.PROPERTY_CLAIM);
        String property = p instanceof String s && !s.isBlank() ? s : null;
        Set<String> departments = new LinkedHashSet<>();
        if (jwt.getClaims().get(TokenRules.DEPARTMENTS_CLAIM) instanceof Collection<?> list) {
            for (Object d : list) {
                if (d instanceof String s && !s.isBlank()) departments.add(s);
            }
        }
        return new Scope(jwt.getSubject(), property, departments);
    }

    public boolean hasProperty() {
        return property != null;
    }

    public boolean inProperty(String propertyCode) {
        return property != null && property.equals(propertyCode);
    }

    public boolean inDepartment(String departmentCode) {
        return departments.contains(departmentCode);
    }

    public boolean owns(String ownerSubject) {
        return subject != null && subject.equals(ownerSubject);
    }

    public void requireProperty(String propertyCode) {
        if (!inProperty(propertyCode)) throw new OutOfScopeException();
    }

    public void requireDepartment(String departmentCode) {
        if (!inDepartment(departmentCode)) throw new OutOfScopeException();
    }

    public void requireOwner(String ownerSubject) {
        if (!owns(ownerSubject)) throw new OutOfScopeException();
    }
}
