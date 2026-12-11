# guest-service

- **Responsibility:** guest and member accounts on **Auth0** (since 2.0-I6a, D-378…D-385). When access-service verifies a Loyalty Membership, guest-service finds or creates the member's account in the WhatsApp-code connection `sms` by mobile number (no password), stores our `guest_id`, the member email and Member ID in the account's `app_metadata`, and sends the welcome email (Member ID + "View my card" link to `/membership?login_hint=<mobile>`) through the resort SMTP (D-379). Also serves the signed-in guest's own profile.
- **Owns:** `guest_db`: `guest_account` (key `guest_id`, our own UUID; `idp_subject` = Auth0 user id, D-378; a copy of the Member ID for Resend welcome, D-383; email optional when there is a mobile, D-384) and an append-only `audit_event`. **Never passwords**; memberships live in access-service (D-120).
- **Audit names (2.0-I4b):** `actor_label` names the calling app (`access-service/<staff username>`, `guest-web`) instead of its Auth0 client id, via `security/AppNames` (ids from `AUTH0_ACCESS_SVC_CLIENT_ID` / `AUTH0_GUEST_WEB_CLIENT_ID`); unknown ids stay as they are.
- **Port (dev):** 8092
- **Design:** MEMBER-LOGIN.md, api.md §3b (dev repo docs)

## Endpoints

| Path | Caller |
|---|---|
| `POST /internal/guests/provision`, `POST /internal/guests/{id}/resend` | access-service only: Auth0 machine token (aud `erp-api`, azp = `AUTH0_ACCESS_SVC_CLIENT_ID`, 2.0-I2/I4) with permission `guests.provision`. Not routed by the gateway |
| `GET /api/v1/portal/me` | signed-in guest: Auth0 token, aud `guest-api`, azp = website app (2.0-I2) |

## Run

```bash
set -a; . ERP_DEV/.env; set +a
cd ERP_DEV/services/guest-service && ./mvnw spring-boot:run      # :8092
```

Needs `GUEST_DB_PASSWORD`, `AUTH0_DOMAIN`, `AUTH0_GUEST_SVC_CLIENT_ID` / `AUTH0_GUEST_SVC_CLIENT_SECRET` (written by `node scripts/app-secret.mjs guest-service AUTH0_GUEST_SVC` in `infra/auth0`), `AUTH0_ACCESS_SVC_CLIENT_ID`, `AUTH0_GUEST_WEB_CLIENT_ID`, `LANDING_PUBLIC_URL` and the `SMTP_*` values (Gmail for now, D-374), plus `guest_db` in Postgres (DAY-ONE §5).

## Test

```bash
cd ERP_DEV/services/guest-service && ./mvnw -B -q test
```

Needs Docker running. `GuestProvisioningTest` (20 tests) runs against a real PostgreSQL (Testcontainers) with a fake Auth0 and a recording mail server. `Auth0GuestIdentityTest` (8 tests) checks the Management API calls against WireMock (2.0 plan §3 "Tests"); the same calls were run on the dev tenant in the I6a spike (DEVLOG 2026-12-10). Expected: `Tests run: 28, Failures: 0, Errors: 0`.
