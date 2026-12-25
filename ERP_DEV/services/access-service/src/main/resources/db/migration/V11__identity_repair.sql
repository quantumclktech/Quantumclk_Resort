-- 2.2-R6a-F1 (Q-219; D-449): employees whose Auth0 job role or scope may differ from access_db because an Auth0 change
-- couldn't be put back, or access-service stopped halfway. The sync job pushes access_db's job role and scope to Auth0
-- (never the blocked flag, which Auth0 owns: AUTHENTICATION §1), then deletes the row and audits IDENTITY_REPAIRED.
-- A row is written before the first changing Auth0 call, in its own transaction, and deleted with the change itself.
-- No foreign key to employee, on purpose: the row is written while the admin action holds the employee row
-- (SELECT … FOR UPDATE), and a foreign key check would need FOR KEY SHARE on that row and wait for the action: a deadlock.
CREATE TABLE identity_repair (
    employee_id  UUID         PRIMARY KEY,
    requested_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    reason       VARCHAR(300) NOT NULL
);
