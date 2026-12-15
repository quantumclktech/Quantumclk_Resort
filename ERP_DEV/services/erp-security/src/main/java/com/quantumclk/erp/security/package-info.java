/**
 * Shared staff and guest token rules for every ERP service (2.2-R2, ADR-007 §1, D-419). SOW §22 role-based access.
 * <p>
 * Holds: the token validator and decoder ({@link com.quantumclk.erp.security.TokenRules}), the ROLE_/PERM_ converter
 * ({@link com.quantumclk.erp.security.Authorities}), the 401/403 bodies for servlet services
 * ({@link com.quantumclk.erp.security.SecurityErrors}) and the {@link com.quantumclk.erp.security.PublicEndpoint} marker.
 * Does not hold: filter chains (each service owns its paths), scope (R3), perm_version (R5).
 */
package com.quantumclk.erp.security;
