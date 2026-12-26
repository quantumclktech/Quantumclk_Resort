# infra/auth0: Auth0 tenant configuration as code

Everything in an Auth0 tenant for this ERP is defined in [`tenant/tenant.yaml`](tenant/tenant.yaml) and applied with the Auth0 Deploy CLI (9.3.0, pinned). Do **not** change settings in the Auth0 dashboard: the next deploy overwrites them, and the next tenant would not have them. Why: [ADR-006](../../docs/02-architecture/adr/ADR-006-auth0-identity.md).

| Tenant | Domain | Use |
|---|---|---|
| dev | `goldenhills-dev.us.auth0.com` | development (free/trial plan, D-361); fake data only |
| staging, prod | not created yet | from the same files (Q-090 plan, Q-094 region) |

## One-time setup per tenant

1. In the Auth0 dashboard: **Applications → Create Application**, name `deploy-cli`, type **Machine to Machine**, API **Auth0 Management API**, permissions: all (dev tenant) or the minimal list (production, to be written).
2. Put three values into `ERP_DEV/.env` (never in chat, docs or code):
   ```
   AUTH0_DOMAIN=goldenhills-dev.us.auth0.com
   AUTH0_DEPLOY_CLIENT_ID=...
   AUTH0_DEPLOY_CLIENT_SECRET=...
   ```

## Use

```powershell
cd ERP_DEV\infra\auth0
npm ci              # once
npm run deploy      # apply tenant/tenant.yaml to the tenant in ERP_DEV/.env
npm run export      # write the live tenant to ./export/ (git-ignored) to compare or learn the format
npm run drift       # export the live tenant and list where it differs from tenant.yaml (exit 1 on drift)
npm run drift -- --read-only-client   # the same with the read-only drift-check app, as GitHub runs it daily
npm test            # tests for the Actions, connection plan, security rules and the permission catalogue (Node's built-in runner)
```

`test/catalogue.test.mjs` (2.2-R4) reads `services/erp-security/src/main/resources/erp/permission-catalog.json`: the `erp-api` scopes here must equal the catalogue codes, roles may bundle only catalogue codes, and machine-only codes (`guests.provision`) stay out of roles. **Adding a permission** is one PR: a scope here, a catalogue row, and the endpoint that checks it. Expected `npm test`: `pass 58`, `fail 0`.

Expected end of `npm run deploy`: `Import Successful`. Expected `npm run drift` on a tenant nobody edited by hand: `No drift: <domain> matches tenant.yaml (apps, connections, roles, APIs, action code).` It also warns that `AUTH0_EXCLUDED_CLIENTS` is deprecated: kept on purpose (see below).

## How the runner works (`scripts/run.mjs`)

- Reads `ERP_DEV/.env`, passes the credentials to the CLI as environment variables only (never written or printed).
- **Security rules before every deploy** ([scripts/tenant-rules.mjs](scripts/tenant-rules.mjs), 2.0-I9a): browser apps only code + refresh and no secret, services only client credentials, sign-in URLs https or local http with no wildcard, brute-force protection on, staff self sign-up off. A file that breaks one is not deployed. The same module drives `npm run drift` (apps, connections, roles, API permissions, action code; secrets are never compared or printed). Map of all sign-in security tests: [SECURITY-TESTS.md](../../docs/02-architecture/identity/SECURITY-TESTS.md).
- **Never touches `deploy-cli`** (`AUTH0_EXCLUDED_CLIENTS`), so a bad file can't lock us out. This per-app exclusion is marked deprecated by Auth0; its replacement only excludes whole resource types, which would stop us managing apps. Pinned CLI version, so it keeps working; revisit when upgrading.
- **Deletes are off.** Objects in the tenant that are not in the file are only reported. To remove them on purpose (dev only): `$env:AUTH0_ALLOW_DELETE="true"; npm run deploy; Remove-Item Env:AUTH0_ALLOW_DELETE`.
- Per-tenant lists in `tenant.yaml` are `@@KEYWORDS@@`, filled from `.env` (comma-separated) or dev defaults:

  | Keyword | `.env` name | Dev default |
  |---|---|---|
  | `@@ERP_WEB_URLS@@` | `AUTH0_ERP_WEB_URLS` | `http://localhost:5173/erp/,http://localhost:8088/erp/` |
  | `@@ERP_WEB_ORIGINS@@` | `AUTH0_ERP_WEB_ORIGINS` | `http://localhost:5173,http://localhost:8088` |
  | `@@GUEST_WEB_URLS@@` | `AUTH0_GUEST_WEB_URLS` | `http://localhost:3000/,http://localhost:8088/` |
  | `@@GUEST_WEB_ORIGINS@@` | `AUTH0_GUEST_WEB_ORIGINS` | `http://localhost:3000,http://localhost:8088` |

## Daily drift check in GitHub (2.2-R5, D-435)

`.github/workflows/auth0-drift.yml` runs `npm run drift -- --read-only-client` every day at 06:00 IST, and on demand (Actions → auth0-drift → Run workflow). A red run lists what differs from `tenant.yaml`: someone edited the dashboard, or a change was merged but not deployed.

- It signs in as the **`drift-check`** app (in `tenant.yaml`): client credentials only, a Management API grant with `read:clients`, `read:connections`, `read:roles`, `read:resource_servers` and `read:actions` only. It can't change the tenant, has no `read:client_keys` (so it can't read any app's secret) and is enabled for no sign-in connection. `test/drift-client.test.mjs` keeps it that way.
- **Not checked by the read-only app: connection options** (brute-force protection, sign-up off). Auth0 shows them only with `read:connections_options`, which also reveals connection secrets (e.g. the Google client secret), so the app doesn't get it (D-438) and the run says "Not checked with the read-only app: connection options…". `npm run drift` with the deploy app on the laptop still checks them; the deploy itself refuses a file that turns them off (security rules above).
- With `--read-only-client`, `run.mjs` uses `AUTH0_DRIFT_CLIENT_ID` / `AUTH0_DRIFT_CLIENT_SECRET`, exports only what drift compares (`AUTH0_INCLUDED_ONLY`: apps, databases, connections, roles, APIs, actions) and refuses `import` and `export`. The deploy app's credentials never go to GitHub.
- **Setup (once, after the deploy that creates `drift-check`):** copy its id and secret into `ERP_DEV/.env` without showing them, `node scripts/app-secret.mjs drift-check AUTH0_DRIFT`, then add both values as repository secrets `AUTH0_DRIFT_CLIENT_ID` and `AUTH0_DRIFT_CLIENT_SECRET` (GitHub → Settings → Secrets and variables → Actions). Check locally first: `npm run drift -- --read-only-client` → `No drift: …`.
- GitHub runs scheduled and manual workflows **only from the default branch** (`main`), so the daily check starts when this workflow reaches `main`. A failed scheduled run is emailed to the person who last changed the workflow's schedule.
- If the secret leaks: rotate the `drift-check` secret in Auth0 and update the two places above. It can only read.

## What is managed (2.0-I1) and what comes later

Managed now: tenant session settings, APIs `erp-api` (20 permissions; `leads.report` + `memberships.report` added in 2.2-R2, D-420; `employees.manage_sales` in 2.2-R5, D-433; `roles.request` for MANAGER in 2.2-R6a, D-441; `grants.manage` for ADMIN in 2.2-R6b, D-453) / `guest-api`, apps `erp-web` / `guest-web`, database `staff-db`, MFA factors and remember-device, attack protection (I1); **roles ADMIN, MANAGER, SALES_EXECUTIVE** with the same permissions as Keycloak today, plus **SALES_ADMIN and MEMBERSHIP** (2.2-R5, D-431/D-432) and the **post-login Action `staff-login`** (I3); **machine app `access-service`** with the minimal Management API permissions (proven in the I4 spike: users read/create/update + app_metadata, roles read, role members add/remove, password tickets, sessions and refresh-token revoke; **no delete:users**), `guests.provision` on `erp-api`, and enabled on `staff-db` so it can create staff accounts (I4). **Look of the sign-in pages** (I7a): `branding`, `themes` (Golden Hills colours from web/src/styles.css, rounded corners, centred card) and `prompts.customText` (our wording for sign-in, OTP and set-password). Later: logo/photo/fonts once there is a public https link, guest WhatsApp OTP and Google (I6), per-app page templates with a custom domain (I7, Q-091), auth emails; new roles from 2.2.

### The post-login Action `staff-login` ([code](tenant/actions/staff-login/code.js), [tests](test/staff-login.test.mjs))
Only for the staff app `erp-web`: staff connection only; refuses accounts with `app_metadata.erp_status = DISABLED` (set by access-service, 2.0-I4) and accounts without an ERP role; adds `https://goldenhills/roles` to the access and ID tokens (permissions come in the standard `permissions` claim); OTP: ADMIN every login; MANAGER, SALES_ADMIN, MEMBERSHIP and SALES_EXECUTIVE on a new device or after 7 days (D-435), all with the authenticator app until the WhatsApp phone factor exists for Sales Executives (D-366). Adds `https://goldenhills/mfa_time` (epoch seconds of this sign-in's OTP) to the access token when the OTP was forced (ADMIN, or a step-up sign-in with `acr_values` multi-factor) or done earlier in the session; never on a token refresh. access-service's step-up check reads it, because Auth0 keeps `amr`/`auth_time` out of access tokens (Q-211, D-409). Adds where the employee works (2.2-R3, D-422) to the access and ID tokens, also on refresh: `https://goldenhills/property_id` (code, e.g. `GHR`) and `https://goldenhills/departments` (codes, primary first), copied from `app_metadata.erp_scope`, which access-service writes; codes are checked against the access_db shapes (`^[A-Z][A-Z0-9_]…$`), bad entries dropped. No or malformed `erp_scope` = no scope claims and the sign-in still works (rollout, D-424). Website and machine logins pass through untouched. After a deploy, check that the live code equals the file (sha256), as done on 2026-12-02.

Plan limits found on the dev tenant: password history, dictionary and "no personal info" need `password-advanced-options` (commented in `tenant.yaml`; production plan Q-090).
