-- 2.0-I8a (D-398): contract step after V5. Staff are linked to Auth0 by employee.idp_subject; the Keycloak user id
-- has been unused since 2.0-I4a and Keycloak is removed. Forward-only.
ALTER TABLE employee DROP COLUMN keycloak_user_id;
