package com.quantumclk.erp.pms.shared;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

/** Writes {@code pms.audit_event} (append-only) inside the caller's transaction: who, what, before/after, reason. */
@Component
public class AuditLog {
    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final Clock clock;

    public AuditLog(JdbcTemplate jdbc, JsonMapper json, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
    }

    public void record(Actor actor, String action, String entityType, UUID entityId, Object before, Object after, String reason) {
        jdbc.update("""
                INSERT INTO pms.audit_event (id, occurred_at, actor_sub, actor_label, action, entity_type, entity_id,
                                             before_json, after_json, reason, correlation_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?)""",
                UUID.randomUUID(), Timestamp.from(clock.instant()), actor.sub(), actor.label(), action, entityType, entityId,
                before == null ? null : json.writeValueAsString(before), after == null ? null : json.writeValueAsString(after),
                reason, CorrelationIdFilter.current());
    }
}
