# access-service

- **Responsibility:** employee profiles; Auth0 Management API provisioning (create user, role, invite email, edit name, block/unblock, sessions, Reset OTP); status sync; `GET /api/v1/me`; account audit. Blueprint "Access Control" service; SOW ERP-08.
- **Owns:** `access_db`: `employee`, `audit_event` (append-only), `idempotency_key`. Never passwords or tokens.
- **Port (dev):** 8091 · **Stack:** Java 21, Spring Boot 4.1.2, Flyway, PostgreSQL 18 (D-115)
- **Design:** [2.0 plan §2A](../../docs/03-phases/phase-2/2.0-identity-auth0-PLAN.md), `infra/auth0/README.md`, `api.md` §3; `docs/02-architecture/identity/AUTHENTICATION.md` (Auth0, rewritten in 2.0-I9a). First ADMIN: `BOOTSTRAP_ADMIN_*` (see `.env.example`) is invited through the normal flow on start while no usable ADMIN exists.

## Status (increment 1)
| Slice | Done |
|---|---|
| S2 skeleton | ✅ JWT resource server (issuer, expiry ±60 s, `aud=erp-api`, JWKS fetched lazily), role/permission mapping (`ROLE_*`, `PERM_*`), shared JSON error body, correlation IDs, `GET /api/v1/me`, Flyway V1, JSON (ECS) logs, health probes |
| S5 onboarding, S6 account management | not yet |

## Build and test
```bash
cd ERP_DEV/services/access-service
./mvnw verify          # ✅ 11 tests; needs Docker (Testcontainers starts PostgreSQL 18)
```
No Maven install is needed: `./mvnw` downloads Maven 3.10.0 once and checks its sha256.

## Run locally
Start the infrastructure first (DAY-ONE §5), then from this folder:
```bash
set -a; . ../../.env; set +a        # loads ACCESS_DB_PASSWORD etc. from ERP_DEV/.env
./mvnw spring-boot:run
curl -s localhost:8091/actuator/health        # ✅ {"status":"UP",...}
curl -s localhost:8091/api/v1/me              # ✅ 401 {"code":"AUTH_REQUIRED",...}
```
| Variable | Default |
|---|---|
| `ACCESS_DB_URL` | `jdbc:postgresql://localhost:5433/access_db` |
| `ACCESS_DB_USER` / `ACCESS_DB_PASSWORD` | `access_svc` / — (required) |
| `AUTH0_DOMAIN`, `AUTH0_ERP_WEB_CLIENT_ID`, `AUTH0_GUEST_WEB_CLIENT_ID` | dev tenant / empty | Token checks (Auth0, 2.0-I2; `azp` allow-lists D-369) |
| `AUTH0_ACCESS_SVC_CLIENT_ID` / `AUTH0_ACCESS_SVC_CLIENT_SECRET` | empty | Auth0 machine app `access-service`: employee accounts (Management API) and the token for guest-service `/internal` (2.0-I4) |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS`, `SMTP_FROM` | Gmail SMTP for now (2.0 plan §2A; resort domain later, Q-093) | Invite email |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | `localhost` / `6379` / empty | Gateway blocklist write on deactivation (D-370) |
| `ERP_GRANTS_MAX_DURATION` | `P7D` | Longest temporary grant (2.2-R6b, D-454; placeholder until the client answers Q-056) |
| `ERP_GRANTS_EXPIRY_INTERVAL` | `PT1M` | How often the expiry job removes due temporary grants (D-456) |
| `PORT` | `8091` |

## S5: employee onboarding (built on Keycloak; history, replaced in 2.0-I4)
- `POST /api/v1/admin/employees` (`employees.manage`, `Idempotency-Key` required): saves the row, then provisions Keycloak (create or adopt user → map role → setup email). 201 `INVITED`, 202 if still pending, `INVITE_EMAIL_FAILED` if SMTP failed.
- `GET /api/v1/admin/employees[?status&role&q&page&size]`, `GET /{id}` (`employees.read`); `POST /{id}/retry-provisioning` (`employees.manage`).
- `AccountJobs`: every `ACCOUNT_SYNC_INTERVAL` (default 5 min) retries pending provisioning, syncs INVITED/ACTIVE from Keycloak, pushes changed scopes, repairs Auth0 job role, scope and user-level permissions (= the ACTIVE temporary grants, 2.2-R6b) for `identity_repair` rows older than 1 minute (2.2-R6a-F1, D-449; audited `IDENTITY_REPAIRED`), deletes idempotency keys older than 24 h; on start invites the bootstrap ADMIN while no ADMIN exists.
- `IdentitySteps` / `IdentityRepairs` (2.2-R6a-F1, Q-219, D-448…D-452): an action's Auth0 calls run with the one that removes access first; a later failure puts earlier changes back; when that fails too (or the service stops halfway) an `identity_repair` row is left for the sync job. Deactivate completes when only ending the sessions is refused (D-450).
- Job roles (`JobRole`): ADMIN, MANAGER, SALES_ADMIN, MEMBERSHIP, SALES_EXECUTIVE, and since 2.3-M5 (V13, D-481) HOUSEKEEPING_SUPERVISOR and HOUSEKEEPER (main department Housekeeping, given only with `roles.assign`; see [housekeeping.md](../../docs/04-modules/housekeeping.md)).
- `GrantService` / `GrantController` (2.2-R6b, D-453…D-456): temporary grants in `temporary_grant` (V12), copied to Auth0 as user-level permissions on erp-api; rules and order in [AUTHENTICATION §3](../../docs/02-architecture/identity/AUTHENTICATION.md).
- Keycloak Admin API via `KeycloakAdminClient` (plain RestClient, client credentials, 3 s connect / 15 s read timeouts). Needs `KC_ACCESS_SERVICE_CLIENT_SECRET`; optional `BOOTSTRAP_ADMIN_*`, `ERP_WEB_ORIGIN`.
- Tests: 18 (`EmployeeOnboardingTest` starts real Keycloak 26.8.2 with `infra/keycloak/gh-staff-realm.json` + Mailpit; about 40 s).

## 2.0-I4b: staff accounts on Auth0 (built)
- `PATCH /{id}` edit (D-391): name, mobile, WhatsApp opt-in, PAN, with `version`; the row is flushed before Auth0 is called (duplicates fail first), the name goes to Auth0 in the same transaction (Auth0 down rolls back).
- `POST /{id}/reset-otp {reason}` (D-392): step-up, not yourself; Auth0 `DELETE /users/{id}/authentication-methods` (grant `delete:authentication_methods`, D-394) then sessions + refresh tokens.
- Statuses `PASSWORD_SET` / `INVITE_EXPIRED` (V6, D-393): `EmployeeService.derive` from Auth0 `logins_count`, `last_password_reset` and `employee.invite_sent_at` (+72 h); the sync job covers them; Resend works from `INVITE_EXPIRED`.
- Tests: `DeriveStatusTest`, `AccountManagementTest` (edit, reset OTP, statuses), `Auth0AdminTest` (WireMock for every Auth0 call). 105 in total.
- Stop a running access-service by its port (8091) before `./mvnw clean test` (LESSONS L-9).

## S6: account management (built on Keycloak; history, replaced in 2.0-I4)
- `PATCH /{id}/status {active, reason}`, `POST /{id}/resend-invite` (`employees.manage`); `PUT /{id}/role {role, reason}` (`roles.assign`); `GET /api/v1/admin/audit` (`audit.read`).
- Order is Keycloak first (disable + logout / role swap + logout), then the database. Guards: self, last admin (advisory lock), reason required, resend 3/hour.
- Tests: 26 (`AccountManagementTest` shares the real Keycloak/Mailpit stack with `EmployeeOnboardingTest` via `KeycloakStack`).

## 2.0-I4a: employee accounts on Auth0 (2026-12-02, on `feature/2.0-auth0`)
- `identity/IdentityAdmin` (interface) + `identity/Auth0Admin` (Management API, client credentials, JDK HttpClient on HTTP/1.1 because the API needs PATCH). Calls and minimal permissions proven against the dev tenant (I4 spike). Replaces `KeycloakAdmin`/`KeycloakAdminClient` (the Keycloak notes above describe Phase 1).
- Create: Auth0 user in `staff-db` (random unknown password, unverified) → role → **72-hour password-change ticket** → **our invite email** (`InviteMailer`; Golden Hills wording, sent through Gmail SMTP as the plan says). Adoption on conflict only by the same email and only if no other employee is linked.
- Status: `ACTIVE` once Auth0 counts a login (first login includes the OTP enrolment).
- Deactivate: `blocked` + `app_metadata.erp_status=DISABLED` + sessions and refresh tokens revoked + gateway blocklist `erp:blocklist:<sub>` (6 min). Deactivate/reactivate and role change need an OTP from the last 5 minutes (`StepUp`, 401 `STEP_UP_REQUIRED`).
- Employees are linked by `employee.idp_subject` (V5; the old `keycloak_user_id` was dropped in V7, 2.0-I8a). Keycloak-era dev employees without a subject were set to DISABLED in 2.0-I8a (D-397).
- Tests: 90 (`Auth0AdminTest` on WireMock; the flow tests use `FakeIdentity` + recorded mail + fake Redis; no Keycloak container, about 1.5 min).

