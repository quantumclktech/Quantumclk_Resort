-- 2.0-I6a (D-378): guest accounts move from Keycloak gh-guests to Auth0. Forward-only.
-- guest_id: our own id for the account, unchanged (access-service stores it as resort_member.guest_user_id).
-- idp_subject: the Auth0 user id ("sms|…" for a WhatsApp-code account, "google-oauth2|…" for Google). Rows created
-- under Keycloak keep a NULL subject until the I8 cutover maps them (2.0 plan §6).
ALTER TABLE guest_account RENAME COLUMN keycloak_user_id TO guest_id;

ALTER TABLE guest_account
    ADD COLUMN idp_subject   VARCHAR(128) UNIQUE,
    -- Member ID shown in the welcome email, so "Resend welcome" needs nothing from access-service.
    ADD COLUMN membership_id VARCHAR(20),
    -- A guest who signs up with a WhatsApp code has a phone number but no email (D-342).
    ALTER COLUMN email DROP NOT NULL,
    ADD CONSTRAINT guest_account_contact CHECK (email IS NOT NULL OR mobile_e164 IS NOT NULL);

COMMENT ON COLUMN guest_account.last_session_id IS 'Auth0 session id (token claim https://goldenhills/sid) of the last counted sign-in';
