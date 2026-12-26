-- pms-service shared tables (2.3-M2 slice 1, ADR-009 §2). Flyway's default schema is pms, so these land in pms.*;
-- each module adds its own tables in its own schema (rooms.*, reservations.*, …).

-- Events to other services (ADR-008 §2, §4): copied from services/erp-events/src/main/resources/erp-events/outbox.sql.
CREATE TABLE outbox_event (
    id             UUID         PRIMARY KEY,
    topic          TEXT         NOT NULL,
    aggregate_type TEXT         NOT NULL,
    aggregate_id   TEXT         NOT NULL,
    type           TEXT         NOT NULL,
    version        INT          NOT NULL CHECK (version >= 1),
    payload        JSONB        NOT NULL,
    correlation_id TEXT,
    occurred_at    TIMESTAMPTZ  NOT NULL,
    seq            BIGSERIAL    NOT NULL,
    sent_at        TIMESTAMPTZ,
    attempts       INT          NOT NULL DEFAULT 0,
    last_error     TEXT
);
CREATE INDEX outbox_event_unsent ON outbox_event (seq) WHERE sent_at IS NULL;
CREATE INDEX outbox_event_sent_at ON outbox_event (sent_at) WHERE sent_at IS NOT NULL;

CREATE TABLE processed_event (
    consumer     TEXT        NOT NULL,
    event_id     UUID        NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (consumer, event_id)
);

-- Who changed what (ADR-004 §B.4), same shape as access-service. Append-only by trigger.
CREATE TABLE audit_event (
    id              UUID PRIMARY KEY,
    occurred_at     TIMESTAMPTZ  NOT NULL,
    actor_sub       VARCHAR(128),              -- Auth0 subject; null only for SYSTEM jobs
    actor_label     VARCHAR(100) NOT NULL,
    action          VARCHAR(50)  NOT NULL,
    entity_type     VARCHAR(30)  NOT NULL,
    entity_id       UUID,
    before_json     JSONB,
    after_json      JSONB,
    reason          TEXT,
    correlation_id  VARCHAR(64)
);
CREATE INDEX audit_event_entity ON audit_event (entity_type, entity_id, occurred_at);

CREATE FUNCTION audit_event_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_event is append-only';
END $$;
CREATE TRIGGER audit_event_no_update_delete BEFORE UPDATE OR DELETE ON audit_event
    FOR EACH ROW EXECUTE FUNCTION audit_event_append_only();
CREATE TRIGGER audit_event_no_truncate BEFORE TRUNCATE ON audit_event
    FOR EACH STATEMENT EXECUTE FUNCTION audit_event_append_only();

-- Saves that may be retried (the room setup save, bulk adds): the same key returns the first answer (ADR-004 §B.5).
CREATE TABLE idempotency_key (
    key            UUID         NOT NULL,
    actor_sub      VARCHAR(128) NOT NULL,
    request_hash   VARCHAR(64)  NOT NULL,
    response_json  JSONB,
    created_at     TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (actor_sub, key)
);
CREATE INDEX idempotency_key_created ON idempotency_key (created_at);
