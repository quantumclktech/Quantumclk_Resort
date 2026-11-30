-- 2.6a-L0 Inquiry intake (D-207 types, D-208 duplicates, consent, gap-free reference).
-- Forward-only. Existing rows keep their data; the old text columns (claimed_by, assigned_to) stay until L1.

-- Inquiry type and source. Existing rows are stays from the website.
ALTER TABLE lead
    ADD COLUMN type VARCHAR(20) NOT NULL DEFAULT 'STAY',
    ADD COLUMN source VARCHAR(20) NOT NULL DEFAULT 'WEBSITE',
    ADD COLUMN event_type VARCHAR(60),
    -- gh-guests token subject of a signed-in guest; NULL for anonymous inquiries.
    ADD COLUMN guest_account_id VARCHAR(64),
    -- Dev-seed rows only (D-211); KPIs outside dev leave them out.
    ADD COLUMN is_sample BOOLEAN NOT NULL DEFAULT false,
    -- Optimistic lock for staff edits (L1+).
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0,
    -- When the "we got it" email went out; NULL = not sent (yet).
    ADD COLUMN ack_sent_at TIMESTAMPTZ,
    -- Digits of the phone number, for the duplicate check ("+91 98450-11223" = "919845011223").
    ADD COLUMN phone_digits VARCHAR(30) GENERATED ALWAYS AS (regexp_replace(phone, '[^0-9]', '', 'g')) STORED;

ALTER TABLE lead ALTER COLUMN type DROP DEFAULT;
ALTER TABLE lead ALTER COLUMN source DROP DEFAULT;

-- Not every inquiry has dates or a room (D-207): the fields each type needs are checked per type.
ALTER TABLE lead
    ALTER COLUMN checkin_date DROP NOT NULL,
    ALTER COLUMN checkout_date DROP NOT NULL,
    ALTER COLUMN room_category DROP NOT NULL,
    ALTER COLUMN guest_count DROP NOT NULL,
    ALTER COLUMN guest_count DROP DEFAULT;

ALTER TABLE lead
    ADD CONSTRAINT lead_type_chk CHECK (type IN ('STAY', 'GROUP_EVENT', 'MEMBERSHIP', 'GENERAL')),
    ADD CONSTRAINT lead_source_chk CHECK (source IN ('WEBSITE', 'PHONE', 'WALK_IN', 'WHATSAPP', 'EMAIL', 'AGENT')),
    ADD CONSTRAINT lead_stay_fields_chk CHECK (type <> 'STAY' OR (
        checkin_date IS NOT NULL AND checkout_date IS NOT NULL AND checkout_date > checkin_date
        AND room_category IS NOT NULL AND guest_count >= 1)),
    ADD CONSTRAINT lead_event_fields_chk CHECK (type <> 'GROUP_EVENT' OR (
        checkin_date IS NOT NULL AND guest_count >= 1 AND event_type IS NOT NULL
        AND (checkout_date IS NULL OR checkout_date >= checkin_date))),
    ADD CONSTRAINT lead_general_fields_chk CHECK (type <> 'GENERAL' OR notes IS NOT NULL);

-- Duplicate check: the same email, or the same last 10 phone digits (with or without +91), with an open lead
-- in the last 24 h (D-208).
CREATE INDEX idx_lead_email_lower ON lead (lower(email), created_at);
CREATE INDEX idx_lead_phone_last10 ON lead (right(phone_digits, 10), created_at);
CREATE INDEX idx_lead_guest_account ON lead (guest_account_id) WHERE guest_account_id IS NOT NULL;

-- Gap-free reference counter (GHR-L-000001 …): taken in the same transaction as the insert, so a failed
-- insert rolls the number back too (same pattern as membership_number_counter, D-117).
CREATE TABLE lead_counter (
    series VARCHAR(10) PRIMARY KEY,
    next_number BIGINT NOT NULL CHECK (next_number >= 1)
);
INSERT INTO lead_counter (series, next_number) VALUES ('GHR-L', 1);

-- Consent given with the inquiry (DPDP): which notice the guest saw and how consent was given.
CREATE TABLE lead_consent (
    id UUID PRIMARY KEY,
    lead_id UUID NOT NULL REFERENCES lead (id),
    notice_version VARCHAR(40) NOT NULL,
    method VARCHAR(10) NOT NULL CHECK (method IN ('WEB', 'VERBAL')),
    recorded_by VARCHAR(100),
    consented_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_lead_consent_lead ON lead_consent (lead_id);

-- Timeline of a lead. L0 writes DUPLICATE_SUBMISSION (a repeat inquiry within 24 h, D-208); L2 adds the rest.
CREATE TABLE lead_activity (
    id UUID PRIMARY KEY,
    lead_id UUID NOT NULL REFERENCES lead (id),
    kind VARCHAR(30) NOT NULL CHECK (kind IN ('DUPLICATE_SUBMISSION', 'NOTE', 'CALL', 'MESSAGE', 'FOLLOW_UP')),
    body TEXT NOT NULL,
    due_at TIMESTAMPTZ,
    done_at TIMESTAMPTZ,
    created_by VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_lead_activity_lead ON lead_activity (lead_id, created_at);
