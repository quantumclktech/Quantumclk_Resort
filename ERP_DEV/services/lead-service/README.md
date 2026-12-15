# lead-service

- **Responsibility:** website inquiry intake (`/api/v1/portal/inquiries`) and sales leads (SOW ERP-01 inquiry forms, ERP-04 Guest Management / CRM). Later units add the claim queue, pipeline, alerts and conversion (2.6a L1–L5).
- **Owns:** `lead_db`: `lead`, `lead_counter`, `lead_consent`, `lead_activity` (Flyway `src/main/resources/db/migration`).
- **Port (dev):** 8093, behind the gateway (:8082) and Caddy (:8088).
- **Design:** [api.md §2.1 and §4](../../docs/02-architecture/api.md), [module doc](../../docs/04-modules/leads.md), [2.6a plan](../../docs/03-phases/phase-2/2.6a-lead-management-PLAN.md).

## Run

```powershell
# from ERP_DEV (loads .env, adds the dev sample leads)
.\run-lead-service.ps1
```
Linux/macOS: `./run-lead-service.sh` from ERP_DEV (same behaviour).

Needs the compose stack (`infra/docker-compose.yml`: Postgres on 5433, Mailpit on 1025/8025). The guest acknowledgement emails appear in Mailpit at http://localhost:8025.

## Settings (environment)

| Variable | Default | What |
|---|---|---|
| `LEAD_DB_URL` / `LEAD_DB_USER` / `LEAD_DB_PASSWORD` | `jdbc:postgresql://localhost:5433/lead_db` / `lead_svc` / — | Database |
| `LEAD_FLYWAY_LOCATIONS` | `classpath:db/migration` | Add `classpath:db/dev-seed` for sample leads (dev only, D-142; the run script does this) |
| `AUTH0_DOMAIN` | `goldenhills-dev.us.auth0.com` | Token issuer `https://<domain>/` (Auth0, 2.0-I2) |
| `AUTH0_ERP_WEB_CLIENT_ID`, `AUTH0_GUEST_WEB_CLIENT_ID` | empty (= nothing accepted) | Apps allowed to call `/api/v1/sales/**` (aud `erp-api`) and `/api/v1/portal/**` (aud `guest-api`); checked against the token's `azp` (D-369) |
| `LEAD_SMTP_HOST` / `LEAD_SMTP_PORT` | `localhost` / `1025` | Mail server for the acknowledgement email (Mailpit in dev; real SMTP = Q-024). Not `SMTP_HOST`: that one is `mailpit`, a name only Docker resolves |
| `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS`, `SMTP_FROM`, `SMTP_REPLY_TO` | empty / `false` / `no-reply@goldenhills.local` | Shared SMTP settings |
| `LEAD_ACK_EMAIL_ENABLED` | `true` | Turn the acknowledgement email off |
| `LEAD_CONSENT_NOTICE_VERSION` | `inquiry-v0-placeholder` | Stored with every consent; change together with the website text (`landing-page/src/app/inquiry-fields.tsx`, Q-203) |

## Test

```powershell
.\mvnw.cmd -B verify -Dsurefire.useManifestOnlyJar=false
```

Docker must be running (Testcontainers starts PostgreSQL 18.7). `-Dsurefire.useManifestOnlyJar=false` is needed on Windows because the space in the folder name breaks Surefire's manifest jar. Expected: `Tests run: 27, Failures: 0, Errors: 0`.
