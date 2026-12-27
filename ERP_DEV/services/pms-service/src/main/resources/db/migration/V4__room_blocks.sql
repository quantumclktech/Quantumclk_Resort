-- 2.3-M4 room blocks (plan §3.1; D-472…D-476). OOO = out of order (leaves room stock once 2.1-A4 exists),
-- OOS = out of service (stays in stock, can't be checked into). Resort dates (Asia/Kolkata), both ends included.
-- One transaction per action (D-232): no PENDING/FAILED states. Overlaps are refused under the room's row lock.
SET search_path TO rooms;

CREATE TABLE room_block (
    id              UUID PRIMARY KEY,
    room_id         UUID         NOT NULL REFERENCES room (id),
    kind            VARCHAR(3)   NOT NULL CHECK (kind IN ('OOO', 'OOS')),
    from_date       DATE         NOT NULL,
    to_date         DATE         NOT NULL,
    reason_code     VARCHAR(20)  NOT NULL CHECK (reason_code IN ('MAINTENANCE', 'DEEP_CLEAN', 'RENOVATION', 'OWNER_USE', 'OTHER')),
    note            VARCHAR(500),
    state           VARCHAR(10)  NOT NULL CHECK (state IN ('SCHEDULED', 'ACTIVE', 'RELEASED', 'CANCELLED')),
    created_by_sub  VARCHAR(128) NOT NULL,
    created_by_label VARCHAR(100) NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    ended_by_sub    VARCHAR(128),
    ended_by_label  VARCHAR(100),
    ended_at        TIMESTAMPTZ,
    ended_on        DATE,                      -- the first resort date the room was free again (stock gives back from here)
    end_reason      VARCHAR(500),
    version         INT          NOT NULL DEFAULT 1,
    CONSTRAINT room_block_dates CHECK (to_date >= from_date),
    CONSTRAINT room_block_other_needs_note CHECK (reason_code <> 'OTHER' OR (note IS NOT NULL AND length(trim(note)) > 0)),
    CONSTRAINT room_block_ended CHECK ((state IN ('RELEASED', 'CANCELLED')) = (ended_at IS NOT NULL))
);

CREATE INDEX room_block_room ON room_block (room_id, from_date);
CREATE INDEX room_block_due ON room_block (state, from_date);
