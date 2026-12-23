-- 2.2-R5 (plan §3.1, D-431/D-432): two more job roles the ERP can give. Same constraint name as V1 created.
ALTER TABLE employee DROP CONSTRAINT employee_job_role_check;
ALTER TABLE employee ADD CONSTRAINT employee_job_role_check
    CHECK (job_role IN ('ADMIN', 'MANAGER', 'SALES_ADMIN', 'MEMBERSHIP', 'SALES_EXECUTIVE'));
