/**
 * Shared by every pms module (ADR-009 §2, schema {@code pms}): security, errors, correlation ids. The shared tables
 * (outbox, processed events, idempotency keys, audit) are in schema {@code pms}.
 */
package com.quantumclk.erp.pms.shared;
