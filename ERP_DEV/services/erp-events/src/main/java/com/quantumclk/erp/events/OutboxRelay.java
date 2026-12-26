package com.quantumclk.erp.events;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes unsent outbox rows to Kafka (ADR-008 §3). One run: take the service's relay lock, lock up to
 * {@code batchSize} unsent rows in write order ({@code FOR UPDATE SKIP LOCKED}), send each with the aggregate id as
 * key and wait for the broker's acknowledgement, then set {@code sent_at}.
 * <ul>
 *   <li>A send failure records {@code attempts} and {@code last_error}, keeps the row, and ends the run, so no later
 *   event overtakes it; the next run tries again.</li>
 *   <li>The relay lock (a transaction-scoped advisory lock per table) lets only one relay run at a time, so order per
 *   aggregate holds even with two instances of a service.</li>
 *   <li>At least once: a crash after the send and before the commit sends the row again. Consumers are idempotent.</li>
 * </ul>
 * The Kafka producer keeps the client defaults {@code acks=all} and idempotence on.
 */
public final class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int MAX_ERROR = 1000;

    private record Row(UUID id, String topic, String aggregateId, EventEnvelope envelope) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final KafkaOperations<String, String> kafka;
    private final JsonMapper json;
    private final String schema;
    private final String table;
    private final int batchSize;
    private final Duration sendTimeout;

    public OutboxRelay(JdbcTemplate jdbc, TransactionTemplate tx, KafkaOperations<String, String> kafka, JsonMapper json,
                       String schema, int batchSize, Duration sendTimeout) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.kafka = kafka;
        this.json = json;
        this.schema = schema;
        this.table = Tables.in(schema).outbox();
        this.batchSize = batchSize;
        this.sendTimeout = sendTimeout;
    }

    /** The same relay sending through another Kafka client (tests: an unreachable broker). */
    public OutboxRelay withKafka(KafkaOperations<String, String> other) {
        return new OutboxRelay(jdbc, tx, other, json, schema, batchSize, sendTimeout);
    }

    /** @return how many rows were sent in this run. */
    public int relayOnce() {
        Integer sent = tx.execute(status -> {
            Boolean mine = jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(hashtext(?))", Boolean.class,
                    "erp-events-relay:" + table);
            if (!Boolean.TRUE.equals(mine)) return 0;

            List<Row> rows = jdbc.query(
                    "SELECT id, topic, aggregate_type, aggregate_id, type, version, payload::text AS payload,"
                            + " correlation_id, occurred_at FROM " + table
                            + " WHERE sent_at IS NULL ORDER BY seq LIMIT ? FOR UPDATE SKIP LOCKED",
                    (rs, i) -> {
                        UUID id = rs.getObject("id", UUID.class);
                        EventEnvelope env = new EventEnvelope(id, rs.getString("type"), rs.getInt("version"),
                                rs.getTimestamp("occurred_at").toInstant(), rs.getString("aggregate_type"),
                                rs.getString("aggregate_id"), rs.getString("correlation_id"),
                                json.readTree(rs.getString("payload")));
                        return new Row(id, rs.getString("topic"), rs.getString("aggregate_id"), env);
                    },
                    batchSize);

            int count = 0;
            for (Row r : rows) {
                try {
                    kafka.send(r.topic(), r.aggregateId(), r.envelope().toJson(json))
                            .get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
                } catch (Exception e) {
                    if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                    String error = describe(e);
                    log.warn("Outbox event {} ({} on {}) not sent, will retry: {}", r.id(), r.envelope().type(), r.topic(), error);
                    jdbc.update("UPDATE " + table + " SET attempts = attempts + 1, last_error = ? WHERE id = ?", error, r.id());
                    break;
                }
                jdbc.update("UPDATE " + table + " SET sent_at = now(), attempts = attempts + 1, last_error = NULL WHERE id = ?", r.id());
                count++;
            }
            return count;
        });
        return sent == null ? 0 : sent;
    }

    /** Deletes rows sent before {@code cutoff} (ADR-008 §3: 7 days). Unsent rows are never deleted. */
    public int deleteSentBefore(Instant cutoff) {
        return jdbc.update("DELETE FROM " + table + " WHERE sent_at IS NOT NULL AND sent_at < ?", Timestamp.from(cutoff));
    }

    private static String describe(Exception e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        String text = root.getClass().getSimpleName() + ": " + root.getMessage();
        return text.length() > MAX_ERROR ? text.substring(0, MAX_ERROR) : text;
    }
}
