# Auth0 setup: a tenant from zero to a working sign-in

For a developer who needs to connect a laptop to the dev tenant, or set up a new tenant (staging or production in 2.0-I8b). The tenant itself is code ([`infra/auth0/tenant/tenant.yaml`](../../../infra/auth0/tenant/tenant.yaml)); this guide covers the steps around it. Command details: [infra/auth0/README.md](../../../infra/auth0/README.md). How sign-in works: [AUTHENTICATION.md](AUTHENTICATION.md) (staff) and [MEMBER-LOGIN.md](MEMBER-LOGIN.md) (members).

**Never change the tenant in the Auth0 dashboard.** The next deploy overwrites it, the next tenant won't have it, and `npm run drift` reports it.

| Tenant | Domain | Status |
|---|---|---|
| dev | `goldenhills-dev.us.auth0.com` | In use (trial plan, D-361); fake data only |
| staging, production | — | 2.0-I8b, after the VPS and the paid plan (Q-090) and the data region (Q-094) |

## A. Joining the existing dev tenant (new developer)
You need values from Ashish; secrets are never sent in chat or committed (`.env` is git-ignored).
1. Copy `ERP_DEV/.env.example` to `ERP_DEV/.env` and ask Ashish for the Auth0 values, by name:
   - `AUTH0_DOMAIN`, `AUTH0_DEPLOY_CLIENT_ID`, `AUTH0_DEPLOY_CLIENT_SECRET`;
   - `AUTH0_ERP_WEB_CLIENT_ID`, `AUTH0_GUEST_WEB_CLIENT_ID`, `AUTH0_ACCESS_SVC_CLIENT_ID` (not secret);
   - `AUTH0_ACCESS_SVC_CLIENT_SECRET`, `AUTH0_GUEST_SVC_CLIENT_ID`, `AUTH0_GUEST_SVC_CLIENT_SECRET`.

   With the deploy values in place you can write the machine apps' values yourself instead (step C4).
2. Staff ERP (`web/.env`, from `web/.env.example`): `VITE_AUTH0_DOMAIN` and `VITE_AUTH0_CLIENT_ID` (= the erp-web client id).
3. Website (`landing-page/.env.local`, from `.env.example`): `NEXT_PUBLIC_AUTH0_DOMAIN` and `NEXT_PUBLIC_AUTH0_CLIENT_ID` (= the guest-web client id).
4. Check the tenant matches the files: `cd ERP_DEV/infra/auth0; npm ci; npm run drift`. Expected: `No drift: goldenhills-dev.us.auth0.com matches tenant.yaml …`.
5. Start the stack ([DAY-ONE](../../00-onboarding/DAY-ONE.md)) and sign in at http://localhost:5173/erp/ with the account an Admin invited you to.

## B. Your own sign-in on dev
- **Staff:** an Admin adds you in Employees (Sales Executive) → invite email → set a password → first sign-in sets up the authenticator app (Google or Microsoft Authenticator). Keep the recovery code Auth0 shows once.
- **First Admin on a new tenant:** set `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_USERNAME`, `BOOTSTRAP_ADMIN_FIRST_NAME`, `BOOTSTRAP_ADMIN_LAST_NAME`, `BOOTSTRAP_ADMIN_MOBILE` in `ERP_DEV/.env`. access-service invites that person at start-up while no usable ADMIN exists (access-service README).
- **Browser test Admin** (dev only): `cd ERP_DEV/e2e; npm run create-admin`, then follow [e2e/README](../../../e2e/README.md).
- **Member (website):** a verified membership gets a welcome email. On dev the WhatsApp code isn't sent: read it from the `phone-sender` Action log ([MEMBER-LOGIN §8](MEMBER-LOGIN.md)).

## C. A new tenant (staging or production, 2.0-I8b)
1. **Create the tenant** in the Auth0 dashboard: the region from Q-094, a name like `goldenhills-staging`, and a plan that has the needed features (Q-090: phone/WhatsApp factor, password-advanced-options).
2. **Deploy app:** Applications → Create Application → `deploy-cli`, Machine to Machine, Auth0 Management API. Give it all permissions on dev; on production, only the list the Deploy CLI needs (to be written with I8b). Put `AUTH0_DOMAIN`, `AUTH0_DEPLOY_CLIENT_ID` and `AUTH0_DEPLOY_CLIENT_SECRET` in that environment's `.env`.
3. **Per-tenant values** in `.env` (comma-separated lists, https only; local `http://localhost` is allowed on dev):
   - `AUTH0_ERP_WEB_URLS` and `AUTH0_ERP_WEB_ORIGINS` (e.g. `https://<host>/erp/` and `https://<host>`);
   - `AUTH0_GUEST_WEB_URLS` and `AUTH0_GUEST_WEB_ORIGINS`;
   - `AUTH0_PHONE_MODE=whatsapp` plus `WHATSAPP_PHONE_NUMBER_ID`, `WHATSAPP_ACCESS_TOKEN`, `WHATSAPP_OTP_TEMPLATE`, `WHATSAPP_OTP_TEMPLATE_LANG`, `WHATSAPP_API_VERSION` (Q-202).

   `mock` is refused on any tenant but dev.
4. **Deploy:** `cd ERP_DEV/infra/auth0; npm ci; npm run deploy`. The first deploy on a new tenant must be **run twice**: the `guest-linking` app has to exist before its id can go into the `guest-login` Action, and the script says so.
   - The deploy first checks the security rules (no password grant, no wildcard or plain-http URLs, brute-force protection on, staff sign-up off) and refuses a file that breaks one.
   - After the deploy it switches every connection to exactly the apps `tenant.yaml` lists.
   - Expected end: `Import Successful`.
5. **Machine app secrets into `.env`:** `node scripts/app-secret.mjs access-service AUTH0_ACCESS_SVC` and `node scripts/app-secret.mjs guest-service AUTH0_GUEST_SVC`. These write the id and secret without printing them. The app client ids (`AUTH0_ERP_WEB_CLIENT_ID`, `AUTH0_GUEST_WEB_CLIENT_ID`) come from Applications → app → Client ID.
6. **Check:** `npm run drift` → no drift. `npm test` → all pass.
7. **Services:** set `AUTH0_*`, `ERP_WEB_URL`, `ERP_WEB_ORIGIN`, `LANDING_PUBLIC_URL` and `SMTP_*` for the services, and the `VITE_*` / `NEXT_PUBLIC_*` values for the two web apps. Then start access-service with `BOOTSTRAP_ADMIN_*` for the first Admin (B).
8. **Branding and texts** come from `tenant.yaml` (I7a). The logo, photo and fonts need a public https link, and a custom login domain needs Q-091.

## D. Secrets: what goes where
| Value | Where it lives | Who reads it |
|---|---|---|
| Deploy app id/secret | `ERP_DEV/.env` | `infra/auth0` scripts only |
| access-service, guest-service app secrets | `ERP_DEV/.env` (written by `app-secret.mjs`) | that service only |
| guest-linking app id/secret | Auth0 Action secret, read from the tenant at deploy, never on disk | Action `guest-login` |
| WhatsApp token | `.env` → Action secret at deploy | Action `phone-sender` |
| E2E Admin password and TOTP setup key | `ERP_DEV/.env` (`E2E_ADMIN_*`) | `ERP_DEV/e2e` only |
| Staff and member passwords, OTP secrets, recovery codes | Auth0 only | nobody else |

Client ids are not secret: they appear in the browser apps. Client secrets, tokens and setup links are never written to logs, docs or chat.

## E. Checks after any change
- `npm test` in `infra/auth0`: Actions, connection plan, security rules, drift logic.
- `npm run drift`: the live tenant still equals the files.
- Service tests (`./mvnw clean test`) run **without** the tenant (local keys + WireMock).
- Browser story on dev: `ERP_DEV/e2e` `npm run e2e` ([SECURITY-TESTS](SECURITY-TESTS.md)).
