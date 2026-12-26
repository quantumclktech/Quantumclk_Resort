-- Room master (2.3-M2 slice 2, plan §3.1; D-152, D-463, D-464). Schema rooms. Nothing is ever deleted: archive.
-- Codes are upper snake (e.g. PREMIUM_QUEEN), made from the name when not given; unique per table.

CREATE TABLE rooms.room_category (
    id          UUID         PRIMARY KEY,
    code        VARCHAR(40)  NOT NULL UNIQUE CHECK (code ~ '^[A-Z][A-Z0-9_]*$'),
    name        VARCHAR(80)  NOT NULL CHECK (length(btrim(name)) > 0),
    sort        INT          NOT NULL DEFAULT 0,
    status      VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    version     INT          NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Buildings or areas rooms are grouped by (board, housekeeping). An admin-managed list (D-464).
CREATE TABLE rooms.room_zone (
    id          UUID         PRIMARY KEY,
    code        VARCHAR(40)  NOT NULL UNIQUE CHECK (code ~ '^[A-Z][A-Z0-9_]*$'),
    name        VARCHAR(80)  NOT NULL CHECK (length(btrim(name)) > 0),
    sort        INT          NOT NULL DEFAULT 0,
    status      VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    version     INT          NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE rooms.room_feature (
    id          UUID         PRIMARY KEY,
    code        VARCHAR(40)  NOT NULL UNIQUE CHECK (code ~ '^[A-Z][A-Z0-9_]*$'),
    name        VARCHAR(80)  NOT NULL CHECK (length(btrim(name)) > 0),
    sort        INT          NOT NULL DEFAULT 0,
    status      VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    version     INT          NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- What a guest books (D-152: Premium Queen, Premium Twin, Suite, Wooden Cottage, Private Pool Cottage; client to confirm, Q-063).
CREATE TABLE rooms.room_type (
    id                 UUID         PRIMARY KEY,
    code               VARCHAR(40)  NOT NULL UNIQUE CHECK (code ~ '^[A-Z][A-Z0-9_]*$'),
    name               VARCHAR(80)  NOT NULL CHECK (length(btrim(name)) > 0),
    category_id        UUID         NOT NULL REFERENCES rooms.room_category (id),
    bed_config         VARCHAR(80),
    base_occupancy     INT          NOT NULL CHECK (base_occupancy BETWEEN 1 AND 20),
    max_adults         INT          NOT NULL CHECK (max_adults BETWEEN 1 AND 20),
    max_children       INT          NOT NULL DEFAULT 0 CHECK (max_children BETWEEN 0 AND 20),
    max_occupancy      INT          NOT NULL CHECK (max_occupancy BETWEEN 1 AND 40),
    extra_bed_allowed  BOOLEAN      NOT NULL DEFAULT false,
    planned_rooms      INT          CHECK (planned_rooms BETWEEN 0 AND 999),
    website_slug       VARCHAR(80),
    sort               INT          NOT NULL DEFAULT 0,
    status             VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    version            INT          NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CHECK (max_occupancy >= base_occupancy),
    CHECK (max_occupancy >= max_adults)
);

-- One sellable key. Status columns (occupancy, housekeeping, service) come with the status engine (2.3-M3).
CREATE TABLE rooms.room (
    id                  UUID         PRIMARY KEY,
    number              VARCHAR(10)  NOT NULL CHECK (number ~ '^[A-Za-z0-9][A-Za-z0-9-]{0,9}$'),
    room_type_id        UUID         NOT NULL REFERENCES rooms.room_type (id),
    zone_id             UUID         NOT NULL REFERENCES rooms.room_zone (id),
    floor               VARCHAR(10),
    connecting_room_id  UUID         REFERENCES rooms.room (id),
    accessible          BOOLEAN      NOT NULL DEFAULT false,
    notes               VARCHAR(500),
    status              VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    version             INT          NOT NULL DEFAULT 0,
    created_by          VARCHAR(128) NOT NULL,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by          VARCHAR(128) NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now()
);
-- A number is unique for ever, ignoring case ("c1" = "C1"), archived rooms included, so history never mixes two rooms.
CREATE UNIQUE INDEX room_number_unique ON rooms.room (lower(number));
CREATE INDEX room_type_active ON rooms.room (room_type_id) WHERE status = 'ACTIVE';

CREATE TABLE rooms.room_feature_link (
    room_id     UUID NOT NULL REFERENCES rooms.room (id),
    feature_id  UUID NOT NULL REFERENCES rooms.room_feature (id),
    PRIMARY KEY (room_id, feature_id)
);
