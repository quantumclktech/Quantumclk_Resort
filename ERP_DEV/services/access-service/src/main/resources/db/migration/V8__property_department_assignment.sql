-- 2.2-R3 (D-422, D-423; 2.2-R3 plan §3.1): where each employee works.
-- access_db is the source of truth for scope; Auth0 app_metadata.erp_scope is a copy pushed by access-service, and
-- tokens carry the codes (property_id, departments), never these UUIDs.

CREATE TABLE property (
    id          UUID         PRIMARY KEY,
    code        VARCHAR(20)  NOT NULL UNIQUE CHECK (code ~ '^[A-Z][A-Z0-9_]{1,19}$'),
    name        VARCHAR(100) NOT NULL,
    status      VARCHAR(10)  NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE')),
    created_at  TIMESTAMPTZ  NOT NULL
);

CREATE TABLE department (
    id           UUID         PRIMARY KEY,
    property_id  UUID         NOT NULL REFERENCES property (id),
    code         VARCHAR(30)  NOT NULL CHECK (code ~ '^[A-Z][A-Z0-9_]{1,29}$'),
    name         VARCHAR(100) NOT NULL,
    status       VARCHAR(10)  NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE')),
    created_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT department_property_code_key UNIQUE (property_id, code),
    -- Target of the composite FK below: an assignment's department must be in the assignment's property.
    CONSTRAINT department_property_id_key UNIQUE (property_id, id)
);

CREATE TABLE employee_assignment (
    id             UUID        PRIMARY KEY,
    employee_id    UUID        NOT NULL REFERENCES employee (id),
    property_id    UUID        NOT NULL REFERENCES property (id),
    department_id  UUID        NOT NULL,
    is_primary     BOOLEAN     NOT NULL,
    assigned_by    UUID,                      -- null only for SYSTEM_* (this migration's backfill)
    assigned_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT employee_assignment_department_fk FOREIGN KEY (property_id, department_id) REFERENCES department (property_id, id),
    CONSTRAINT employee_assignment_employee_department_key UNIQUE (employee_id, department_id)
);
-- At most one primary department per employee.
CREATE UNIQUE INDEX employee_assignment_one_primary ON employee_assignment (employee_id) WHERE is_primary;
CREATE INDEX employee_assignment_department ON employee_assignment (department_id);

-- scope_changed_at: last assignment change; scope_synced_at: last successful push to Auth0. The sync job pushes
-- employees whose scope_synced_at is null or older than scope_changed_at (plan §3.2).
ALTER TABLE employee
    ADD COLUMN scope_changed_at TIMESTAMPTZ,
    ADD COLUMN scope_synced_at  TIMESTAMPTZ;

-- One resort for now, ready for more (D-149). Fixed UUID so tests and seeds can name it.
INSERT INTO property (id, code, name, status, created_at)
VALUES ('00000000-0000-4000-8000-000000000001', 'GHR', 'Golden Hills Resort', 'ACTIVE', now());

-- Placeholder departments until the client answers Q-053 (D-423). DINING (ERP-11) and HR (ERP-14) are paid add-ons:
-- added only when the client confirms them (Rule 2).
INSERT INTO department (id, property_id, code, name, status, created_at)
SELECT gen_random_uuid(), '00000000-0000-4000-8000-000000000001', d.code, d.name, 'ACTIVE', now()
FROM (VALUES ('FRONT_OFFICE', 'Front Office'),
             ('RESERVATIONS', 'Reservations'),
             ('HOUSEKEEPING', 'Housekeeping'),
             ('MAINTENANCE',  'Maintenance'),
             ('ACCOUNTS',     'Accounts'),
             ('MEMBERSHIP',   'Membership'),
             ('SALES',        'Sales'),
             ('SPA',          'Spa'),
             ('ADMIN',        'Administration')) AS d (code, name);

-- Backfill (plan §9 point 1, approved): ADMIN and MANAGER (GM, property-wide) → ADMIN; SALES_EXECUTIVE → SALES.
-- Every existing employee, whatever their status, gets exactly one primary assignment.
CREATE TEMPORARY TABLE v8_backfill ON COMMIT DROP AS
SELECT e.id AS employee_id, gen_random_uuid() AS assignment_id, d.id AS department_id, d.code AS department_code
FROM employee e
JOIN department d ON d.property_id = '00000000-0000-4000-8000-000000000001'
                 AND d.code = CASE e.job_role WHEN 'SALES_EXECUTIVE' THEN 'SALES' ELSE 'ADMIN' END;

INSERT INTO employee_assignment (id, employee_id, property_id, department_id, is_primary, assigned_by, assigned_at)
SELECT assignment_id, employee_id, '00000000-0000-4000-8000-000000000001', department_id, true, NULL, now()
FROM v8_backfill;

UPDATE employee SET scope_changed_at = now() WHERE id IN (SELECT employee_id FROM v8_backfill);

-- Same audit trail as every other employee change (plan §3.1); actor is the migration.
INSERT INTO audit_event (id, occurred_at, actor_id, actor_label, action, entity_type, entity_id, before_json, after_json,
                         reason, outcome)
SELECT gen_random_uuid(), now(), NULL, 'SYSTEM_MIGRATION', 'EMPLOYEE_ASSIGNMENT_CHANGED', 'EMPLOYEE', employee_id,
       jsonb_build_object('property', NULL, 'departments', jsonb_build_array()),
       jsonb_build_object('property', 'GHR', 'departments', jsonb_build_array(department_code)),
       'V8 backfill by job role (2.2-R3, D-422)', 'SUCCESS'
FROM v8_backfill;
