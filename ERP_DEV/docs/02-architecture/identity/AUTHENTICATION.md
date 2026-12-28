# Staff sign-in and employee accounts (Auth0)

How employees get an account, sign in, and lose access again. **Staff only**: members and website guests are in [MEMBER-LOGIN.md](MEMBER-LOGIN.md).

- Decisions:
  - [ADR-006](../adr/ADR-006-auth0-identity.md) (Auth0, supersedes ADR-002 Keycloak);
  - 2.0 plan [§2A staff onboarding and OTP](../../03-phases/phase-2/2.0-identity-auth0-PLAN.md) (D-189…D-193);
  - D-366…D-376 (I3–I5), D-391…D-395 (I4b), D-409 (step-up claim).
- Tenant setup (people's guide): [AUTH0-SETUP.md](AUTH0-SETUP.md). Tenant as code: [`infra/auth0`](../../../infra/auth0/README.md).
- Every security check and its test: [SECURITY-TESTS.md](SECURITY-TESTS.md). API details: [api.md](../api.md) §1–§3.
- History: Phase 1 used Keycloak (realm `gh-staff`, ADR-002). It was replaced in 2.0 and removed in 2.0-I8a (D-399); git history keeps the old version of this file.

## 1. Rules
1. **Auth0 is the single source of truth for sign-in:** passwords, the authenticator-app OTP, tokens, sessions, and the blocked flag. Tenant `goldenhills-dev.us.auth0.com` for dev (D-361); staging and production tenants come in 2.0-I8b.
2. `access_db` holds the **employee profile and ERP data only**, linked to Auth0 by `employee.idp_subject` (e.g. `auth0|…`). **No password, OTP, token or setup link is ever stored or logged by the ERP.**
3. Standard OpenID Connect only: Authorization Code + PKCE in the browser, client credentials between services. No password grant, no implicit flow, no ERP-made tokens. `npm run deploy` refuses a tenant file that breaks this ([SECURITY-TESTS](SECURITY-TESTS.md) §6).
4. The Auth0 Management API credentials exist only in **access-service** (`AUTH0_ACCESS_SVC_CLIENT_ID` / `AUTH0_ACCESS_SVC_CLIENT_SECRET` in `ERP_DEV/.env`). They never reach the browser, the gateway or another service.
5. Every endpoint enforces authorization on the **backend**. Hiding a menu in React is cosmetic only.
6. An Auth0 failure never leaves an employee half-created without a visible status and a retry path (§10).

## 2. Who does what
| Component | Responsibilities |
|---|---|
| **Auth0** (connection `staff-db`, app `erp-web`) | Sign-in pages (Universal Login, Golden Hills look, Identifier First D-390), password policy (12+ characters), authenticator-app OTP and recovery code, brute-force lockout, access and refresh tokens, sessions, blocked flag. The **post-login Action `staff-login`** refuses non-staff and disabled accounts, adds the roles and the OTP time to the token, and asks for the OTP per role |
| **access-service** | Employee profiles; Management API calls (create user, role, setup link, block/unblock, end sessions, remove the authenticator, rename); invite email; status sync; `/api/v1/me`; the step-up check; the gateway blocklist entry on deactivate; audit |
| **api-gateway** | Single entry point. Checks the token (signature, issuer, expiry, `aud=erp-api`, `azp` = staff app) before routing; refuses blocklisted employees, and tokens older than a permission change, at once; rate limits; correlation ids. No admin credentials |
| **Other services** (lead, guest, …) | Check the token again themselves (defence in depth), then the permission, the record scope and the state transition; write audit entries |
| **web** (React, `@auth0/auth0-spa-js`) | Sign-in page whose cards start the Auth0 sign-in. Tokens and the rotating refresh token are kept **in memory only**. On `STEP_UP_REQUIRED` it signs in again with the OTP. Menus follow `/me` (cosmetic) |

## 3. Roles and permissions
Job roles are **Auth0 roles**, defined in `infra/auth0/tenant/tenant.yaml`. Permissions belong to the API `erp-api`; with RBAC on, Auth0 puts them in the standard `permissions` claim. The `staff-login` Action adds the job roles as `https://goldenhills/roles`. The services map roles → `ROLE_x` and permissions → `PERM_x` (shared library `erp-security`, 2.2-R2). **Access checks use permissions only** (`hasAuthority('PERM_x')`); role names are for display (ADR-007, D-420). The target role list (nine more roles, created module by module) is in [ADR-007](../adr/ADR-007-rbac-model.md).

| Role | Who (SOW §22 / SRS §11.1) |
|---|---|
| `ADMIN` | "Super Admin" (Owner/MD): employees, roles, audit log |
| `MANAGER` | "Resort Manager (GM)" plus the Blueprint's Sales Supervisor permissions |
| `SALES_ADMIN` | Sales Admin (D-221, D-431): Sales Performance, leads oversight, membership verification as fallback, manages Sales Executives only; CR-001 |
| `MEMBERSHIP` | SOW §22 Membership (D-432): membership records and payment verification |
| `SALES_EXECUTIVE` | Blueprint §10, not in SOW §22 ([CR-001](../../01-requirements/CHANGE_REQUESTS.md)) |

| Permission | ADMIN | MANAGER | SALES_ADMIN | MEMBERSHIP | SALES_EXECUTIVE |
|---|:-:|:-:|:-:|:-:|:-:|
| `employees.read` | ✓ | ✓ | ✓ |  | |
| `employees.manage` (create, edit, activate, deactivate, resend invite, Reset OTP) — **sensitive** (D-440) | ✓ | |  |  | |
| `employees.manage_sales` (the same actions, **Sales Executives only**; 2.2-R5, D-433) | | | ✓ | | |
| `roles.assign` — **sensitive** (D-440) | ✓ | |  |  | |
| `roles.request` (ask for a job role; an Admin decides; endpoint from 2.2-R6a slice 3, D-441) | | ✓ |  |  | |
| `grants.manage` (give, approve, reject, revoke temporary per-person permissions; 2.2-R6b) — **sensitive** (D-453) | ✓ | |  |  | |
| `audit.read` | ✓ | |  |  | |
| `leads.read_queue`, `leads.read_assigned` | ✓ | ✓ | ✓ |  | ✓ |
| `leads.read_team`, `leads.assign`, `leads.reassign` | ✓ | ✓ | ✓ |  | |
| `leads.claim` | | ✓ |  |  | ✓ |
| `memberships.register`, `memberships.read_own` | ✓ | ✓ | ✓ |  | ✓ |
| `memberships.read_all`, `memberships.verify` (never one's own registration, D-118) | ✓ | ✓ | ✓ | ✓ | |
| `leads.report`, `memberships.report` (Sales Performance: leads and memberships per executive, D-137/D-140; SALES_ADMIN from 2.2-R5, D-420) | ✓ | | ✓ |  | |

**Sensitive permissions (2.2-R6a, D-440):** `employees.manage` and `roles.assign`. A role holding one of them (today only ADMIN) is a *sensitive role*: from R6a slice 3, giving it needs a second Admin's approval with step-up OTP (four-eyes, D-224, D-443). The flag lives in the permission catalogue; `infra/auth0/test/catalogue.test.mjs` checks that ADMIN is the only sensitive role.

SALES_ADMIN and MEMBERSHIP exist in Auth0 from 2.2-R5 slice 1; the ERP can give them from slice 2 (an ADMIN with `roles.assign`, D-433). Both may skip the OTP on a known device for 7 days, like MANAGER and SALES_EXECUTIVE (D-435); only ADMIN passes it at every sign-in.

`guests.provision` on `erp-api` is held only by the **access-service machine app**, for its calls to guest-service.

**Assignable-roles table (2.2-R6a, D-222, D-442, D-447).** Who may give which role is data: `role_assignment_rule` in access_db, keyed by the giver's *permission* (ADR-007 §1). Default: `roles.assign` gives Manager, Sales Admin, Membership and Sales Executive, and Administrator only through four-eyes (`PUT …/role` answers 409 `APPROVAL_REQUIRED`; ask with a role request instead); `employees.manage` and `employees.manage_sales` give Sales Executive on create; `roles.request` (MANAGER) asks for Sales Admin, Membership or Sales Executive. A role change still needs `roles.assign`; the table then says which roles. Lowering an Administrator needs no approval (last-Admin and never-yourself guards stay). `RoleAssignmentPolicy` reads the table on every decision; `GET /api/v1/admin/role-rules` shows it.

**Temporary grants (2.2-R6b, D-148, D-453…D-456).** An Administrator (`grants.manage`, fresh OTP) gives one employee one extra permission for 1 hour to 7 days (`ERP_GRANTS_MAX_DURATION`, placeholder until Q-056) with a reason. Only a permission in use (catalogue ENFORCED or MENU), only one the giver holds, never one the job role already gives, never to yourself, ACTIVE employees only, one open grant per employee and permission. A sensitive permission (`employees.manage`, `roles.assign`, `grants.manage`) waits for **another** Administrator (four-eyes, D-224; refused with only one usable Admin, D-443); undecided after 7 days it expires. `temporary_grant` (access_db V12) is the source; Auth0 holds a copy as a **user-level permission** on erp-api, which RBAC puts in the same `permissions` claim as the role's, so menus and checks need no change. Giving adds it in Auth0, then writes the change marker: the current token is refused at its next call and the next one carries the grant. Revoking removes it in Auth0 **first**, then the marker, then ends the sessions as best effort; if Auth0 refuses the removal, the grant stays ACTIVE (never "ended" while Auth0 still grants it). A failed undo leaves an `identity_repair` row; the sync job then sets the person's Auth0 user-level permissions to exactly their ACTIVE grants, removing strays first, so a user-level permission added by hand in the Auth0 dashboard is removed at the next repair of that employee. Endpoints: [api.md](../api.md). **Expiry:** a job every minute (`ERP_GRANTS_EXPIRY_INTERVAL`) removes due grants from Auth0 the same way and marks them EXPIRED; a row another instance holds is skipped, and one Auth0 refuses stays ACTIVE and is retried, so a grant outlives its time by about a minute, or as long as Auth0 refuses. **Deactivation** ends the person's ACTIVE grants (REVOKED, "Employee deactivated") and cancels waiting ones; if Auth0 refuses the removal there, the deactivation still completes (the account is blocked) and a repair record makes the sync job remove it. A role change keeps grants (D-456).

**Role requests and four-eyes (2.2-R6a slice 3, D-222, D-224, D-443, D-444).** A Manager asks for a role for an employee (`roles.request`); an Admin approves or rejects. Giving ADMIN is always a request, even from an Admin, and **another** Admin approves it (four-eyes). Asking for ADMIN and approving any request need a fresh OTP (D-191). The requester never decides their own request (also a database CHECK). With only one usable Admin a four-eyes request is refused (D-443) — the OWNER approves once that role exists (2.9-P6). One open request per employee; open requests expire after 7 days. Approving applies the change exactly like Change role (Auth0 first, sessions ended, next call refused); if Auth0 is down nothing changes, the request becomes FAILED and can be approved again. Every step is audited against the employee. Endpoints: [api.md](../api.md). The text below describes R5 and is kept for history.

In the ERP (2.2-R5, D-433), an Admin (`employees.manage` + `roles.assign`) can create and give **Sales Executive, Sales Admin and Membership**; a role change stays inside the main department (D-425), otherwise departments and role change together. A Sales Admin (`employees.manage_sales`) creates and manages **Sales Executives only** (403 "You can manage Sales Executives only.") and changes no roles or departments. ADMIN and MANAGER are never given from the ERP until R6 (D-222); the first Admin comes from the bootstrap (§4 step 6).

**Every endpoint declares its check** (2.2-R2, D-421): `@PreAuthorize("hasAuthority('PERM_x')")`, or `@PreAuthorize("isAuthenticated()")` for a caller's own data, or `@PublicEndpoint(reason = …)`. The `EndpointRulesTest` in each service fails the build otherwise, and also on any role-name check. Public endpoints today: `POST /api/v1/portal/inquiries` only (anonymous website inquiries; gateway rate limit, honeypot, 24 h duplicate check). Own-data endpoints: `GET /api/v1/me`, `GET /api/v1/portal/membership/me`, `GET /api/v1/portal/me`, `GET /api/v1/portal/inquiries/me`.

**The permission catalogue (2.2-R4, D-427…D-429).** `services/erp-security/src/main/resources/erp/permission-catalog.json` is the one list of permissions. Each row has the module, the SOW §22 control, a label, and a status:
- ENFORCED: an endpoint in the listed services checks it;
- MENU: it only opens a menu entry (`leads.read_team`);
- RESERVED: it is granted already, but the feature isn't built (the five lead-queue permissions, `plannedIn` 2.6a-L1…L5).

The same file holds the staff menu rules, `/api/v1/me` `modules` comes from them (`anyOf` / `unlessAnyOf`):

| Module | Shown with any of | Hidden with any of |
|---|---|---|
| `dashboard` | `employees.read` | `leads.report` (D-137) |
| `employees` | `employees.read` | |
| `leads` | `leads.read_team` | `leads.report` (D-137) |
| `memberships` | `memberships.register`, `memberships.read_all` | |
| `audit` | `audit.read` | |

So ADMIN → employees, memberships, audit; MANAGER → dashboard, employees, leads, memberships; SALES_EXECUTIVE → memberships (D-135). A RESERVED permission opens no menu.

Build checks: each service's `PermissionRulesTest` (its `PERM_` codes match the catalogue both ways, plus generated denied/allowed tests per endpoint, D-231), and infra/auth0 `catalogue.test.mjs` (`erp-api` scopes = catalogue codes; `guests.provision` in no role). **Adding a permission** is one PR: a scope in `tenant.yaml`, a catalogue row, and the endpoint that checks it.

**Scope (2.2-R3, D-422…D-425).** Where an employee works lives in access_db (`property`, `department`, `employee_assignment`, §9). access-service copies it to Auth0 `app_metadata.erp_scope = { "property": "GHR", "departments": ["SALES", …] }` (primary first) on create, on every department change, and from the sync job (every 5 min and ~1 min after start) for any employee whose `scope_changed_at` is newer than `scope_synced_at`. The staff-login Action puts it in the access and ID tokens as `https://goldenhills/property_id` (code) and `https://goldenhills/departments` (codes), also on refresh (2.2-R3 slice 4; tests in infra/auth0 `staff-login.test.mjs`). A changed scope reaches the token at the next sign-in or refresh; a department change also ends the sessions. Services read scope **only from the token**, through `Scope` in `erp-security`; a record outside it throws `OutOfScopeException`, which every service answers exactly like "not found" (404). A token without scope claims (rollout, D-424) has an empty scope: it matches nothing.

**Name (Q-221, D-483).** The staff-login Action puts the employee's full name in the **access token** as `https://goldenhills/name` (`TokenRules.NAME_CLAIM`), also on refresh, from the Auth0 profile that access-service writes on create and edit. pms-service stores it with each room change and shows it in the room history, "Cleaned by" and "changed by". Without the claim (an older token, or an account that only has an email) the Auth0 user id is stored instead. `staff-login.test.mjs` checks that every claim in `TokenRules` is one the Action sets.

**Permission changes take effect at the next call (2.2-R5, D-434; replaces the D-223 `perm_version` claim).** A role change, a department change or a Reset OTP ends the person's sessions in Auth0 (as before) and, after that, access-service writes `erp:permchanged:<auth0 user id>` = the change time in epoch seconds to Redis, with a 6-minute TTL (access token 5 min + skew). The gateway's `StaffBlocklistFilter` reads it together with the blocklist in one Redis call: a token issued **before** that second gets 401 `PERMISSIONS_CHANGED`; the web app refreshes once and otherwise signs in again, and the new token carries the new roles, permissions and scope. A token from the same second passes (under a second, accepted). The blocklist wins over the marker; a marker that can't be read refuses the token; Redis down → 503 (fail closed, D-370). The marker write is best effort: if Redis fails, the change stands and the old token works until it expires (≤ 5 min), as before R5. Deactivation keeps its own blocklist key.
**Role previews are not roles (2.2-P1, D-437).** The staff web has a "Role previews" page (`#previews`, `web/src/dashboards/`) showing what the eight planned roles' home screens will look like: Reception, Reservations Manager, Housekeeping Supervisor, Housekeeper, Accounts, Maintenance, Spa / Facilities and Owner. They show made-up sample data under a banner, and no button does anything. A preview creates no Auth0 role, no permission, no catalogue module and no `/me` change. The page is shown only to holders of `roles.assign` (today ADMIN), and only when `VITE_ROLE_PREVIEWS=true` (on by default in `npm run dev`, off in a build unless set). Each real role is still created with its first module (ADR-007 §4 rule 7, D-417); that unit then replaces the preview's sample source with an API source of the same shape, and removes the preview from the list.

Authorization order in every service (Blueprint §11):
1. No valid token → **401**.
2. Permission missing → **403**.
3. Record outside the caller's scope → **404**.
4. State change not allowed → **409**.
5. Audit entry.

## 4. Getting an account (2.0 plan §2A)

```mermaid
sequenceDiagram
  autonumber
  actor A as Admin
  participant W as web
  participant S as access-service
  participant DB as access_db
  participant Z as Auth0 (Management API)
  participant M as SMTP
  actor E as New employee
  A->>W: Employees → Add employee (name, email, username, mobile, PAN, WhatsApp pref)
  W->>S: POST /api/v1/admin/employees (Idempotency-Key)
  S->>DB: INSERT employee PENDING_PROVISIONING
  S->>Z: create user in staff-db (random unknown password, erp_status INVITED)
  S->>Z: add role SALES_EXECUTIVE
  S->>Z: password-change ticket (72 h, marks email verified, returns to /erp/?login_hint=email)
  S->>M: invite email "You've been added to the Golden Hills ERP" with the link
  S->>DB: idp_subject, INVITED, invite_sent_at; audit
  E->>Z: opens the link → "Set your password"
  E->>W: signs in (email → password) → "Protect your account": scan QR, enter code, keep the recovery code
  W-->>E: role home screen (Sales Executive → Memberships)
```

1. **Add employee.**
   - Fields: first and last name, email, username, mobile, PAN, and the WhatsApp preference (default off).
   - Checks:
     - email is stored lowercase;
     - username `^[a-z0-9._-]{3,50}$`;
     - mobile in E.164;
     - PAN shape (only a masked PAN and a keyed hash are kept, D-139);
     - email, username, mobile and PAN are unique.
   - An `Idempotency-Key` makes a double click return the first result.
2. **Auth0 account.** It is created in `staff-db` with a random password nobody knows. `app_metadata.erp_status` is `INVITED`, and the job role is assigned.
3. **Invite email.**
   - Sent by **access-service** through the resort SMTP (`SMTP_*` in `ERP_DEV/.env`), not by Auth0.
   - It names the role and who added the person, and holds the one-time link.
   - It never contains a password or a code (tested).
   - The link is an Auth0 password-change ticket: it works once, lasts **72 hours**, and marks the email as verified when used.
4. **Set password** on Auth0's page (12 or more characters; breached passwords refused).
5. **First sign-in** from the ERP sign-in page:
   - card → email → password → **authenticator enrolment**: scan the QR (or "Trouble Scanning?" for the text key), enter the code;
   - Auth0 then shows a **recovery code once** ("Almost There!");
   - the ERP opens the role's home screen.
6. **First Admin (bootstrap).**
   - While no non-disabled ADMIN exists, access-service invites the person named in `BOOTSTRAP_ADMIN_*` (`ERP_DEV/.env`) through the same flow (access-service README).
   - The E2E test Admin is made by `ERP_DEV/e2e` `npm run create-admin` (dev tenant only, D-407).

## 5. Signing in (every session)

```mermaid
sequenceDiagram
  autonumber
  actor E as Employee
  participant W as web (auth0-spa-js)
  participant Z as Auth0 Universal Login
  participant G as api-gateway
  participant S as service
  E->>W: /erp/ → card "Sales Admin" or "Sales Executive"
  W->>Z: /authorize (erp-web, code + PKCE, audience erp-api, login_hint)
  E->>Z: email → password → 6-digit code (if the role/device rule asks)
  Z->>Z: Action staff-login: staff connection? not disabled? has an ERP role? → roles + scope (property_id, departments) + name + OTP rule + mfa_time
  Z-->>W: code → tokens (access 5 min, rotating refresh, ID)
  W->>G: GET /api/v1/me (Bearer)
  G->>G: signature (JWKS), iss, exp, aud=erp-api, azp=erp-web, blocklist
  G->>S: forward
  S-->>W: profile, roles, permissions, modules → role home
```

1. **Sign-in pages.** Passwords and codes are typed only on Auth0's pages (Identifier First: email first, then the password, D-390). Wrong attempts count towards the lockout: 10 tries, then a block that the user lifts from an unlock email (`attackProtection`).
2. **OTP rule** (Action `staff-login`, D-190, D-366):

   | Role | Factor | When asked |
   |---|---|---|
   | ADMIN | Authenticator app | **Every sign-in** (no "remember this browser") |
   | MANAGER | Authenticator app | New browser, or after 7 days |
   | SALES_EXECUTIVE | Authenticator app until WhatsApp OTP exists (2.0-I6b, Q-202) | New browser, or after 7 days |

   Someone holding several roles gets the strictest rule.
3. **Refusals by the Action:**
   - not the staff connection;
   - `erp_status = DISABLED`, which is the safety net if the Auth0 block was missed;
   - no ERP role.

   Auth0 sends the user back to the ERP with the reason, and the ERP shows it.
4. **Token checks** (gateway and every service, Spring resource server):
   - JWKS signature;
   - `iss` = the tenant;
   - `exp`/`nbf` with 60 s skew;
   - `aud` contains `erp-api`;
   - **`azp` is the staff app**: staff and website share one issuer, so the app that obtained the token keeps them apart (D-369).

   Failures give **401** `AUTH_REQUIRED`; a missing permission gives **403** `FORBIDDEN`. The gateway also refuses blocklisted employees (§7).
5. **Tokens issued:**
   - access token: JWT for `erp-api`, **5 minutes**;
   - refresh token: rotating, 30 minutes idle and 10 hours at most, so a session lasts one shift (Q-019);
   - ID token: for the app only.
6. **Dashboard.** `GET /api/v1/me` returns the profile from `access_db` plus roles, permissions and modules from the token. The modules come from the permission catalogue's menu rules (§3); the web builds the menu and the home screen from them (Sales Executive → Memberships, Admin → Employees). Screens check permissions with `usePermission` / `<Can>` (web `src/permissions.tsx`, 2.2-R4). A link to a module the account lacks says "You don't have access to …"; no modules at all says "Your account has no ERP screens yet. Ask an administrator."; a refused action (403) says "You don't have permission to do this." Hiding is cosmetic; the backend checks every request.

### React token and session handling
- `@auth0/auth0-spa-js` with `cacheLocation: "memory"` and rotating refresh tokens: nothing in localStorage or sessionStorage, so XSS can't read tokens.
  - After a page reload, the ERP checks the Auth0 session silently. Without a custom login domain (Q-091), browsers may block that, so staff press the card once; an Admin enters the code again.
- Before each API call the SDK returns a valid token, refreshing it when needed. **401** → one forced refresh and retry → still 401 → back to the sign-in page. **403** → a "no access" message, no retry. **401 `STEP_UP_REQUIRED`** → sign-in with the OTP (below).
- The invite link returns with `?login_hint=<email>`, so the sign-in page has the email filled in.

### Step-up for risky actions (D-191, D-409)
Deactivate, reactivate, role change and Reset OTP need an **OTP from the last 5 minutes**.
- **What the server checks.** The `staff-login` Action writes the time of this sign-in's OTP into the access token as `https://goldenhills/mfa_time`:
  - "now" when the OTP is forced (ADMIN, or a step-up sign-in);
  - an earlier OTP's own time if the session already had one;
  - never on a token refresh.

  access-service accepts the action if that time is at most 5 minutes old (60 s clock skew), otherwise **401 `STEP_UP_REQUIRED`**.
- **What the browser does.** The web signs in again with `acr_values` multi-factor and `max_age=300`. Auth0 then always asks for the code, even on a remembered browser. After that the action can be retried.
- **Why a custom claim.** Auth0 keeps the standard `amr`/`auth_time` out of access tokens; only the ID token has them. The 2.0-I9a browser test found this (Q-211).

## 6. Signing out and session end
- **Sign out** calls Auth0 logout (the Auth0 session ends too) and returns to the ERP sign-in page.
- When the refresh token reaches its idle or maximum lifetime, the next refresh fails and the ERP shows the sign-in page.
- Invalid tokens (bad signature, wrong issuer, audience or app, expired) get 401 at the gateway and in every service.

## 7. Account changes (Admin, `employees.manage`)

| Status (`employee.status`) | Meaning |
|---|---|
| `PENDING_PROVISIONING` | Saved in the ERP; the Auth0 account isn't complete yet (retry runs automatically) |
| `INVITED` | Auth0 account and invite sent; link not used yet |
| `INVITE_EMAIL_FAILED` | Auth0 account exists but the email failed: Resend |
| `PASSWORD_SET` | Link used (Auth0 `last_password_reset` after the invite); first sign-in still pending |
| `INVITE_EXPIRED` | Still `INVITED` 72 h after the invite: Resend |
| `ACTIVE` | Signed in at least once (`logins_count > 0`) |
| `DISABLED` | Deactivated |

The status sync job (every 5 minutes, `ACCOUNT_SYNC_INTERVAL`) reads Auth0 and applies these rules. `DISABLED` wins, and `ACTIVE` is never demoted.

| Action | API | What happens |
|---|---|---|
| **Deactivate** (reason, step-up) | `PATCH /api/v1/admin/employees/{id}/status {active:false}` | Auth0 `blocked=true` + `erp_status=DISABLED` → all sessions and refresh tokens removed → **gateway blocklist** entry in Redis (6 min, longer than an access token lives), so the very next API call is 401 → DB `DISABLED` + audit. If the block fails, nothing changes (502, "try again"). If only ending the sessions is refused, the deactivation still completes (blocked people can't sign in or refresh, and the blocklist stops the last token); the audit records `sessionsEnded: false` and why (D-450) |
| **Activate** (reason, step-up) | same, `{active:true}` | Auth0 unblocked → status from Auth0 (`ACTIVE`, or back to the invite states) |
| **Resend invite** | `POST …/{id}/resend-invite` | For `INVITED`, `INVITE_EXPIRED` and `INVITE_EMAIL_FAILED`; a new 72-hour link; at most 3 per hour (counted from the audit log). Whether the older link stops working is open (Q-212) |
| **Edit** | `PATCH …/{id}` with `version` | Name, mobile, WhatsApp preference, PAN; a stale `version` → 409. A name change is copied to Auth0. Only changed fields are audited (PAN masked) |
| **Reset OTP** (reason, step-up, not on yourself) | `POST …/{id}/reset-otp` | Lost phone: sessions ended first, then all authenticators removed in Auth0 (D-448); the next sign-in asks to enrol again (D-392) |
| **Change role** (reason, step-up, `roles.assign`) | `PUT …/{id}/role` | Sessions ended first, then other job roles removed and the new one added (D-448), so the new permissions apply at the next sign-in. A failure puts the old role back (D-449) |
| **Retry provisioning** | `POST …/{id}/retry-provisioning` | For `PENDING_PROVISIONING` / `INVITE_EMAIL_FAILED` |
| **Change departments** (reason, step-up; `roles.assign` if the role changes) | `PUT …/{id}/assignment` | Mover rule (D-226, D-425): the new main department must allow the job role, else the request carries the new role and the old one is removed in Auth0. Auth0 first (sessions ended, then role, then `erp_scope`, D-448; a failure puts the earlier ones back, D-449), then the rows and audit; the new scope applies at the next sign-in. Not yet linked to Auth0: rows only, the sync job pushes later |

**Guards (409):**
- no self-deactivation and no removing your own ADMIN role (also through a department change);
- the last active ADMIN can't be deactivated or demoted (advisory lock);
- a reason is required (400);
- employees are never deleted, only deactivated (an Auth0 delete permission isn't even granted).

## 8. Admin view of employees
The Employees page (Admin; Sales Admin for Sales Executives; Manager read-only) shows each employee's name, username, email, masked PAN, mobile, role and **account status** (§7, with the reason).
- Under the role, each row shows the employee's **departments**, main one first (2.2-R3).
- Buttons appear only where they can work: **Edit**, **Departments** (not on disabled rows: main department, extra departments, reason; says when the move changes the role and refuses moves the ERP can't make, D-425), **Resend invite** (invite states), **Retry**, **Reset OTP** (linked and ACTIVE, never on your own row), **Deactivate** / **Activate**.
- **Add employee**: without `roles.assign`, Sales Executives only with Sales as main department (D-138); with `roles.assign` (Administrator) a **Job role** picker offers Sales Executive, Sales Admin and Membership, and the main department follows the role (Sales, or Membership for the Membership role; D-433). Optional extra departments.
- **2.2-R6a:** the **Role** button appears wherever the caller can give or ask for another role (assignable-roles table, D-442): with `roles.assign` also Manager, lowering an Administrator to Manager, and Administrator marked *needs a second Administrator* (sent as a four-eyes request); with `roles.request` (Manager) roles marked *needs approval* (sent as a request). Tabs **Role requests** (approve / reject others' requests, cancel your own) and **Permissions** (`roles.assign`, read-only catalogue with sensitive flags and holders). Clicking a name opens the **staff page** (`#employees/staff/<id>`): role, its permissions (`roles.assign`), open request, access history (`audit.read`). Add employee with `roles.assign` also offers Manager (main department Administration). The R5 text below is kept for history.
- **Role** (`roles.assign`, 2.2-R5): opens *Change role* for a Sales Executive, Sales Admin or Membership employee (never an Administrator or Manager, never your own row). It offers the roles the main department allows (mover rule D-425; Sales → Sales Executive or Sales Admin); to change department and role together, use **Departments**. Reason and step-up OTP; the person's next click is refused until they sign in again (D-434).
- **Sales Admin** (`employees.manage_sales`, no `employees.manage`): sees Add employee (Sales Executives only) and the row buttons only on Sales Executive rows; no Departments and no Role. The server applies the same rule; any other target answers 403 "You can manage Sales Executives only.", shown as the server says it (a 403 with code `FORBIDDEN` shows the web's own "You don't have permission to do this.").
- **Sales Performance** is the second tab (D-137).
- **Audit log** (`audit.read`) lists who did what, when and why.

## 9. Data (access_db)
```text
employee
  id UUID PK, idp_subject VARCHAR(128) UNIQUE NULL      -- Auth0 user id; set once the account exists (V5; keycloak_user_id dropped in V7)
  first_name, last_name, email (lowercase, unique), username (unique), mobile_e164 (unique)
  pan_masked, pan_hash (keyed hash, unique)             -- D-139; never the full PAN
  job_role ADMIN | MANAGER | SALES_EXECUTIVE             -- copy for display; authorization always reads the token
  whatsapp_opt_in, status (§7), status_reason, invite_sent_at (V6)
  scope_changed_at, scope_synced_at (V8)               -- last assignment change / last push of the scope to Auth0
  created_by, updated_by, created_at, updated_at, version (optimistic lock)
property             -- V8 (2.2-R3, D-422): one row today, GHR "Golden Hills Resort", fixed id 00000000-0000-4000-8000-000000000001
  id, code (unique, what the token carries), name, status ACTIVE | INACTIVE
department           -- V8: 9 placeholder codes until Q-053 (D-423): FRONT_OFFICE, RESERVATIONS, HOUSEKEEPING, MAINTENANCE,
                     --     ACCOUNTS, MEMBERSHIP, SALES, SPA, ADMIN. No DINING / HR until those add-ons are confirmed.
  id, property_id, code (unique per property), name, status
employee_assignment  -- V8: where an employee works
  employee_id, property_id, department_id, is_primary, assigned_by (null = SYSTEM_*), assigned_at
  unique (employee, department); at most one primary per employee; department must be in the same property (composite FK)
  V8 backfill: ADMIN and MANAGER → ADMIN, SALES_EXECUTIVE → SALES (primary), audited as EMPLOYEE_ASSIGNMENT_CHANGED by SYSTEM_MIGRATION
audit_event   -- append-only (trigger refuses UPDATE/DELETE/TRUNCATE)
idempotency_key
```
**Never stored:** passwords, OTP secrets, recovery codes, tokens, setup links.

## 10. When things fail
| # | Case | What happens | Admin sees |
|---|---|---|---|
| F1 | Auth0 down while creating | Row stays `PENDING_PROVISIONING`, 202; the sync job retries | "retrying automatically" + Retry |
| F2 | Email already in Auth0 | Our own earlier attempt is adopted; anything else stays pending with the reason | Retry once resolved |
| F3 | Invite email fails | `INVITE_EMAIL_FAILED`; the Auth0 account stays | Resend |
| F4 | Link expired (72 h) | Auth0 shows the link is invalid; status `INVITE_EXPIRED` | Resend |
| F5 | Auth0 refuses or rate-limits a change (403, 429, 5xx, timeout) | Nothing changes, **502** "try again"; access-service logs the reason. The call that removes access runs first (sessions end before a role, scope or OTP change; Deactivate blocks first), so stopping after any call never leaves more access than before (D-448) | Error message; retry |
| F6 | Deactivated employee still holds a token | Refused at once by the gateway blocklist; Redis down → staff paths 503 (fail closed) | — |
| F7 | Auth0 down during sign-in | No new sign-ins; existing tokens work until they expire | Health alert (later) |
| F8 | Signing key rotated | Services fetch the new JWKS key | — |
| F9 | Password guessing | Auth0 brute-force block after 10 tries + unlock email; suspicious-IP throttling | Auth0 logs |
| F10 | Two Admins edit at once | `version` check → 409 | "changed by someone else" |
| F11 | Management API secret leaked | Rotate it in Auth0; the app has only the scopes in `tenant.yaml` `clientGrants` (no delete user) | Incident runbook (Phase 7) |
| F12 | An Auth0 call fails after an earlier one in the same action changed something (role, scope) | The earlier changes are put back at once (D-449). If that fails too, or access-service stops halfway, an `identity_repair` row (access_db) is left and the sync job sets Auth0's job role and scope back to access_db within one run (5 min), audited `IDENTITY_REPAIRED`. access_db owns job role and scope; Auth0 owns the blocked flag, which is never pushed | 502 "…being set back automatically. Try again later." |

## 11. Security notes
- **Least privilege:** access-service's Management API scopes are only these (`tenant.yaml` `clientGrants`):
  - users read/create/update, `app_metadata`;
  - roles read, role members add/remove;
  - password tickets;
  - sessions and refresh tokens delete;
  - authentication methods delete.

  It can assign any role, so the code assigns only job roles, and only `roles.assign` callers may ask (audited).
- **Staff and website are kept apart** by audience plus `azp` (D-369). The staff app may use only the `staff-db` connection, never Google; `scripts/connections.mjs` enforces this after every deploy.
- **Drift:** `npm run drift` shows any hand edit in the Auth0 dashboard.
- **Never logged:** tokens, Authorization headers, passwords, setup links, client secrets.
- **Secrets:** only in `ERP_DEV/.env` (git-ignored); CI runs gitleaks.
- **Personal data (DPDP):** email, mobile and PAN are PII. PAN is stored masked and hashed. Retention comes from the client (Q-022).
- **Data region:** Auth0 tenant region and privacy notice: Q-094.

## 12. Tests
See [SECURITY-TESTS.md](SECURITY-TESTS.md): each check with its unit/integration test, the tenant rule and drift checks, and the browser story in [`ERP_DEV/e2e`](../../../e2e/README.md). That browser story runs on the dev tenant: Admin sign-in, invite → password → OTP enrolment, Reset OTP, deactivate.
