-- Room status engine (2.3-M3 plan §3.1; D-467…D-470). Three independent parts per room; the overall code
-- (READY, VC, VD, OC, OD, OOO, OOS) is worked out in code (RoomStatus.derive), never stored.

-- Rooms start VACANT · DIRTY · IN_SERVICE (D-468): housekeeping checks each room before it is sold.
ALTER TABLE rooms.room
    ADD COLUMN occupancy         VARCHAR(10) NOT NULL DEFAULT 'VACANT'
        CHECK (occupancy IN ('VACANT', 'OCCUPIED')),
    ADD COLUMN housekeeping      VARCHAR(10) NOT NULL DEFAULT 'DIRTY'
        CHECK (housekeeping IN ('DIRTY', 'CLEANING', 'CLEAN', 'INSPECTED')),
    ADD COLUMN service           VARCHAR(14) NOT NULL DEFAULT 'IN_SERVICE'
        CHECK (service IN ('IN_SERVICE', 'OUT_OF_SERVICE', 'OUT_OF_ORDER')),
    -- The front-office stay in the room (2.4); set exactly while occupied.
    ADD COLUMN stay_ref          VARCHAR(64),
    -- Checked by status changes only; master edits use "version", so the two never block each other.
    ADD COLUMN status_version    INT         NOT NULL DEFAULT 0,
    ADD COLUMN status_changed_at TIMESTAMPTZ,
    ADD CONSTRAINT room_stay_while_occupied CHECK ((occupancy = 'OCCUPIED') = (stay_ref IS NOT NULL));

-- Every status change, kept for ever (who, when, from, to, why). Append-only like pms.audit_event.
CREATE TABLE rooms.room_status_history (
    id              UUID         PRIMARY KEY,
    room_id         UUID         NOT NULL REFERENCES rooms.room (id),
    dimension       VARCHAR(12)  NOT NULL CHECK (dimension IN ('OCCUPANCY', 'HOUSEKEEPING', 'SERVICE')),
    from_value      VARCHAR(14)  NOT NULL,
    to_value        VARCHAR(14)  NOT NULL,
    derived_before  VARCHAR(5)   NOT NULL,
    derived_after   VARCHAR(5)   NOT NULL,
    source          VARCHAR(12)  NOT NULL CHECK (source IN ('USER', 'SYSTEM', 'FRONT_OFFICE')),
    override        BOOLEAN      NOT NULL DEFAULT false,
    reason_code     VARCHAR(30),
    note            VARCHAR(500),
    stay_ref        VARCHAR(64),
    actor_sub       VARCHAR(128),
    actor_label     VARCHAR(100) NOT NULL,
    at              TIMESTAMPTZ  NOT NULL,
    correlation_id  VARCHAR(64)
);
CREATE INDEX room_status_history_room ON rooms.room_status_history (room_id, at DESC);

CREATE FUNCTION rooms.room_status_history_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'room_status_history is append-only';
END $$;
CREATE TRIGGER room_status_history_no_update_delete BEFORE UPDATE OR DELETE ON rooms.room_status_history
    FOR EACH ROW EXECUTE FUNCTION rooms.room_status_history_append_only();
CREATE TRIGGER room_status_history_no_truncate BEFORE TRUNCATE ON rooms.room_status_history
    FOR EACH STATEMENT EXECUTE FUNCTION rooms.room_status_history_append_only();

-- Resort-wide room settings, one row. Inspection before READY is ON by default (D-151, D-470; client to confirm Q-059).
-- Per-type override, the daily cleaning time and the settings screen come in 2.3-M6.
CREATE TABLE rooms.room_setting (
    id                   SMALLINT    PRIMARY KEY CHECK (id = 1),
    inspection_required  BOOLEAN     NOT NULL DEFAULT true,
    version              INT         NOT NULL DEFAULT 0,
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now()
);
INSERT INTO rooms.room_setting (id) VALUES (1);
