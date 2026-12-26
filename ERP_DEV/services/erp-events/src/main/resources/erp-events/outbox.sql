-- erp-events tables (ADR-008 §2, §4). Copy into the service's Flyway migrations (same columns; a schema prefix
-- if the service uses one, then set erp.events.schema). Kept idempotent so tests can run it on every start.

-- One row per event, written in the same transaction as the business change. The relay sets sent_at.
CREATE TABLE IF NOT EXISTS outbox_event (
    id             UUID         PRIMARY KEY,          -- = the event id
    topic          TEXT         NOT NULL,
    aggregate_type TEXT         NOT NULL,
    aggregate_id   TEXT         NOT NULL,             -- Kafka key: keeps order per aggregate
    type           TEXT         NOT NULL,
    version        INT          NOT NULL CHECK (version >= 1),
    payload        JSONB        NOT NULL,             -- ids and codes only, never personal data (ADR-004 §B.6)
    correlation_id TEXT,
    occurred_at    TIMESTAMPTZ  NOT NULL,
    seq            BIGSERIAL    NOT NULL,             -- write order, ties broken inside one transaction
    sent_at        TIMESTAMPTZ,
    attempts       INT          NOT NULL DEFAULT 0,
    last_error     TEXT
);
CREATE INDEX IF NOT EXISTS outbox_event_unsent ON outbox_event (seq) WHERE sent_at IS NULL;
CREATE INDEX IF NOT EXISTS outbox_event_sent_at ON outbox_event (sent_at) WHERE sent_at IS NOT NULL;

-- One row per (consumer, event) handled, inserted in the same transaction as the consumer's change.
CREATE TABLE IF NOT EXISTS processed_event (
    consumer     TEXT        NOT NULL,
    event_id     UUID        NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (consumer, event_id)
);
