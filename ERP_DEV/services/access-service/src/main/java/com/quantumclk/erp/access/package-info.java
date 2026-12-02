/**
 * access-service: employee profiles and Auth0 account management for the Golden Hills Resort ERP (2.0-I4).
 *
 * <p>SOW ERP-08 (user management, role-based access); Phase 1 Blueprint "Access Control" service.
 * Auth0 owns credentials, sessions, MFA and account status; this service stores profiles linked by the Auth0
 * subject (employee.idp_subject) and never stores passwords, OTPs or tokens (ADR-006).
 * Design: docs/02-architecture/identity/AUTHENTICATION.md.
 */
package com.quantumclk.erp.access;
