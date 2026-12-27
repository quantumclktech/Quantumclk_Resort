-- 2.3-M5 (plan §3.5, D-481; ADR-007 §2): HOUSEKEEPING_SUPERVISOR and HOUSEKEEPER, created with the room board and the
-- housekeeping screens. Only an ADMIN with roles.assign gives them (no REQUEST rule: Q-050 is still open). Neither role
-- holds a sensitive permission, so no four-eyes. Same constraint names as V9 / V10 created.
ALTER TABLE employee DROP CONSTRAINT employee_job_role_check;
ALTER TABLE employee ADD CONSTRAINT employee_job_role_check
    CHECK (job_role IN ('ADMIN', 'MANAGER', 'SALES_ADMIN', 'MEMBERSHIP', 'SALES_EXECUTIVE', 'HOUSEKEEPING_SUPERVISOR', 'HOUSEKEEPER'));

ALTER TABLE role_assignment_rule DROP CONSTRAINT role_assignment_rule_target_role_check;
ALTER TABLE role_assignment_rule ADD CONSTRAINT role_assignment_rule_target_role_check
    CHECK (target_role IN ('ADMIN', 'MANAGER', 'SALES_ADMIN', 'MEMBERSHIP', 'SALES_EXECUTIVE', 'HOUSEKEEPING_SUPERVISOR', 'HOUSEKEEPER'));

ALTER TABLE role_request DROP CONSTRAINT role_request_from_role_check;
ALTER TABLE role_request ADD CONSTRAINT role_request_from_role_check
    CHECK (from_role IN ('ADMIN', 'MANAGER', 'SALES_ADMIN', 'MEMBERSHIP', 'SALES_EXECUTIVE', 'HOUSEKEEPING_SUPERVISOR', 'HOUSEKEEPER'));
ALTER TABLE role_request DROP CONSTRAINT role_request_to_role_check;
ALTER TABLE role_request ADD CONSTRAINT role_request_to_role_check
    CHECK (to_role IN ('ADMIN', 'MANAGER', 'SALES_ADMIN', 'MEMBERSHIP', 'SALES_EXECUTIVE', 'HOUSEKEEPING_SUPERVISOR', 'HOUSEKEEPER'));

INSERT INTO role_assignment_rule (id, giver_permission, target_role, mode, reason, changed_at)
VALUES (gen_random_uuid(), 'roles.assign', 'HOUSEKEEPING_SUPERVISOR', 'GIVE', 'Housekeeping roles (2.3-M5, D-481)', now()),
       (gen_random_uuid(), 'roles.assign', 'HOUSEKEEPER', 'GIVE', 'Housekeeping roles (2.3-M5, D-481)', now());
