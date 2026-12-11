-- 2.0-I4b (D-393, 2.0 plan §2A): the real invite status.
-- PASSWORD_SET   = the set-password link was used (Auth0 last_password_reset after invite_sent_at), not yet signed in.
-- INVITE_EXPIRED = still INVITED 72 h after invite_sent_at (the set-password ticket's lifetime); Resend gives a new link.
-- invite_sent_at is set on every invite and resend. Rows invited before this migration keep NULL and never expire on
-- their own (no guessed timestamp); a Resend sets it.
ALTER TABLE employee DROP CONSTRAINT employee_status_check;
ALTER TABLE employee ADD CONSTRAINT employee_status_check CHECK (status IN
    ('PENDING_PROVISIONING', 'INVITED', 'INVITE_EMAIL_FAILED', 'PASSWORD_SET', 'INVITE_EXPIRED', 'ACTIVE', 'DISABLED'));
ALTER TABLE employee ADD COLUMN invite_sent_at TIMESTAMPTZ;
