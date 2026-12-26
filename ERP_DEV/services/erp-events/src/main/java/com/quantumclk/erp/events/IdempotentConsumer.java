package com.quantumclk.erp.events;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs a consumer's work at most once per event (ADR-008 §4). In one transaction: record
 * {@code (consumer, eventId)} in {@code processed_event}; if it was already there, skip; otherwise run the work. If
 * the work fails, the record rolls back with it and the event can be retried. Joins the caller's transaction if
 * there is one.
 */
public final class IdempotentConsumer {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final String table;

    public IdempotentConsumer(JdbcTemplate jdbc, TransactionTemplate tx, String schema) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.table = Tables.in(schema).processed();
    }

    /** @return true if the work ran, false if this consumer had already handled the event. */
    public boolean handleOnce(String consumer, EventEnvelope event, Runnable work) {
        return handleOnce(consumer, event.eventId(), work);
    }

    /** Same as {@link #handleOnce(String, EventEnvelope, Runnable)} for callers that only have the id. */
    public boolean handleOnce(String consumer, UUID eventId, Runnable work) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            int inserted = jdbc.update("INSERT INTO " + table + " (consumer, event_id) VALUES (?, ?) ON CONFLICT DO NOTHING",
                    consumer, eventId);
            if (inserted == 0) return false;
            work.run();
            return true;
        }));
    }
}
