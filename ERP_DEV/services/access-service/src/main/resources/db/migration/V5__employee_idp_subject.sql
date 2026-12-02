-- 2.0-I4 (ADR-006, D-371): employees are linked to Auth0 by the token subject, e.g. "auth0|65f…" (not a UUID).
-- Expand step: the old keycloak_user_id column stays (unused, read-only) until the Keycloak cutover in 2.0-I8 drops it.
-- Existing rows start without a subject; "Retry" provisioning creates or adopts their Auth0 account by email.
ALTER TABLE employee ADD COLUMN idp_subject VARCHAR(128);
ALTER TABLE employee ADD CONSTRAINT employee_idp_subject_unique UNIQUE (idp_subject);
