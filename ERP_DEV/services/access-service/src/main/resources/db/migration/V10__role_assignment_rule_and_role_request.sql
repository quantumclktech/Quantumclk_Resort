-- 2.2-R6a (plan §3.2, §3.3; D-222, D-224, D-442, D-444, D-447).
-- role_assignment_rule: which permission lets a caller give (GIVE) or ask for (REQUEST) which job role. A sensitive
-- target role (D-440, today ADMIN) is never given directly: the service turns its GIVE into a four-eyes request.
CREATE TABLE role_assignment_rule (
    id               UUID PRIMARY KEY,
    giver_permission VARCHAR(64)  NOT NULL,
    target_role      VARCHAR(32)  NOT NULL
        CHECK (target_role IN ('ADMIN', 'MANAGER', 'SALES_ADMIN', 'MEMBERSHIP', 'SALES_EXECUTIVE')),
    mode             VARCHAR(16)  NOT NULL CHECK (mode IN ('GIVE', 'REQUEST')),
    active           BOOLEAN      NOT NULL DEFAULT true,
    reason           VARCHAR(500) NOT NULL,
    changed_by       UUID,
    changed_at       TIMESTAMPTZ  NOT NULL,
    CONSTRAINT role_assignment_rule_pair UNIQUE (giver_permission, target_role)
);

INSERT INTO role_assignment_rule (id, giver_permission, target_role, mode, reason, changed_at)
SELECT gen_random_uuid(), p, r, m, 'Default table (2.2-R6a, D-447)', now()
FROM (VALUES ('roles.assign', 'ADMIN', 'GIVE'),
             ('roles.assign', 'MANAGER', 'GIVE'),
             ('roles.assign', 'SALES_ADMIN', 'GIVE'),
             ('roles.assign', 'MEMBERSHIP', 'GIVE'),
             ('roles.assign', 'SALES_EXECUTIVE', 'GIVE'),
             ('employees.manage', 'SALES_EXECUTIVE', 'GIVE'),
             ('employees.manage_sales', 'SALES_EXECUTIVE', 'GIVE'),
             ('roles.request', 'SALES_ADMIN', 'REQUEST'),
             ('roles.request', 'MEMBERSHIP', 'REQUEST'),
             ('roles.request', 'SALES_EXECUTIVE', 'REQUEST')) AS seed(p, r, m);

-- role_request: a role change waiting for an Admin (REQUEST from a MANAGER, FOUR_EYES for a sensitive role). Used
-- from slice 3. The requester never decides their own request (D-444), and an employee has one pending request at most.
CREATE TABLE role_request (
    id              UUID PRIMARY KEY,
    employee_id     UUID         NOT NULL REFERENCES employee (id),
    from_role       VARCHAR(32)  NOT NULL
        CHECK (from_role IN ('ADMIN', 'MANAGER', 'SALES_ADMIN', 'MEMBERSHIP', 'SALES_EXECUTIVE')),
    to_role         VARCHAR(32)  NOT NULL
        CHECK (to_role IN ('ADMIN', 'MANAGER', 'SALES_ADMIN', 'MEMBERSHIP', 'SALES_EXECUTIVE')),
    kind            VARCHAR(16)  NOT NULL CHECK (kind IN ('REQUEST', 'FOUR_EYES')),
    reason          VARCHAR(500) NOT NULL,
    requested_by    UUID         NOT NULL,
    requested_at    TIMESTAMPTZ  NOT NULL,
    status          VARCHAR(16)  NOT NULL
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED', 'EXPIRED', 'FAILED')),
    decided_by      UUID,
    decided_at      TIMESTAMPTZ,
    decision_reason VARCHAR(500),
    expires_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT role_request_not_own_decision CHECK (decided_by IS NULL OR decided_by <> requested_by)
);

CREATE UNIQUE INDEX role_request_one_pending ON role_request (employee_id) WHERE status = 'PENDING';
CREATE INDEX role_request_status ON role_request (status, requested_at);
