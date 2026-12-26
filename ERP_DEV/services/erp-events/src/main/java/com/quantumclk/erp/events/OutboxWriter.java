package com.quantumclk.erp.events;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import tools.jackson.databind.json.JsonMapper;

/**
 * Writes an event into the service's {@code outbox_event} table, inside the caller's transaction (ADR-008 §2).
 * Business code calls this and never Kafka: if the transaction rolls back, the event is gone with it; if Kafka is
 * down, the row waits for the relay.
 */
public final class OutboxWriter {
    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final String table;
    private final Clock clock;

    public OutboxWriter(JdbcTemplate jdbc, JsonMapper json, String schema, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.table = Tables.in(schema).outbox();
        this.clock = clock;
    }

    /** @return the event id. Refused outside a transaction: the row must commit with the change it describes. */
    public UUID write(NewEvent e) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("OutboxWriter.write must run inside the transaction of the change it describes");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO " + table
                        + " (id, topic, aggregate_type, aggregate_id, type, version, payload, correlation_id, occurred_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)",
                id, e.topic(), e.aggregateType(), e.aggregateId(), e.type(), e.version(),
                json.writeValueAsString(e.payload()), e.correlationId(), Timestamp.from(clock.instant()));
        return id;
    }
}
