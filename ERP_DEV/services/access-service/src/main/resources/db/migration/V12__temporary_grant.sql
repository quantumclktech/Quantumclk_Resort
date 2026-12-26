-- 2.2-R6b (plan §3.4; D-148, D-224, D-444, D-454, D-455): temporary grants. One extra permission for one employee for a
-- limited time, with a reason. This table is the source; Auth0 holds a copy as user-level (direct) permissions on erp-api.
-- kind DIRECT: given and active at once. FOUR_EYES: a sensitive permission (D-440, D-453) that another Administrator
-- approves. The duration counts from activation (starts_at), so a four-eyes grant gets its full time after approval.
-- Open = PENDING, FAILED (an approval Auth0 refused; can be approved again) or ACTIVE: at most one per employee and
-- permission. The requester never decides (D-444, as role_request).
CREATE TABLE temporary_grant (
    id              UUID PRIMARY KEY,
    employee_id     UUID         NOT NULL REFERENCES employee (id),
    permission      VARCHAR(64)  NOT NULL,
    kind            VARCHAR(16)  NOT NULL CHECK (kind IN ('DIRECT', 'FOUR_EYES')),
    duration_hours  INTEGER      NOT NULL CHECK (duration_hours >= 1),
    reason          VARCHAR(500) NOT NULL,
    requested_by    UUID         NOT NULL,
    requested_at    TIMESTAMPTZ  NOT NULL,
    status          VARCHAR(16)  NOT NULL
        CHECK (status IN ('PENDING', 'ACTIVE', 'REJECTED', 'CANCELLED', 'EXPIRED', 'REVOKED', 'FAILED')),
    decided_by      UUID,
    decided_at      TIMESTAMPTZ,
    decision_reason VARCHAR(500),
    starts_at       TIMESTAMPTZ,
    expires_at      TIMESTAMPTZ,
    ended_at        TIMESTAMPTZ,
    ended_by        UUID,
    end_reason      VARCHAR(500),
    CONSTRAINT temporary_grant_not_own_decision CHECK (decided_by IS NULL OR decided_by <> requested_by),
    CONSTRAINT temporary_grant_active_has_period
        CHECK (status <> 'ACTIVE' OR (starts_at IS NOT NULL AND expires_at IS NOT NULL AND expires_at > starts_at))
);

CREATE UNIQUE INDEX temporary_grant_one_open ON temporary_grant (employee_id, permission)
    WHERE status IN ('PENDING', 'FAILED', 'ACTIVE');
CREATE INDEX temporary_grant_due ON temporary_grant (expires_at) WHERE status = 'ACTIVE';
CREATE INDEX temporary_grant_employee ON temporary_grant (employee_id, requested_at);
