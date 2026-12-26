/**
 * Events between services (2.1-A1, ADR-008): a transactional outbox ({@link com.quantumclk.erp.events.OutboxWriter}),
 * a relay that publishes it to Kafka ({@link com.quantumclk.erp.events.OutboxRelay}), idempotent consumers
 * ({@link com.quantumclk.erp.events.IdempotentConsumer}) and dead-letter topics
 * ({@link com.quantumclk.erp.events.DeadLetters}). Wired by {@link com.quantumclk.erp.events.ErpEventsAutoConfiguration}.
 * SOW: platform support for ERP-02, ERP-03, ERP-07, ERP-09.
 */
package com.quantumclk.erp.events;
