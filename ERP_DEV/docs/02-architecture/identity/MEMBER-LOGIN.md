# Member and guest sign-in on the website (Auth0)

Customers of the Golden Hills Privilege Club (Loyalty Members, SOW ERP-05) and website guests. They sign in with a **6-digit code sent on WhatsApp** or with **Google**; there are no passwords (D-194, D-342). Staff sign-in is separate: [AUTHENTICATION.md](AUTHENTICATION.md).

- Decisions:
  - [ADR-006](../adr/ADR-006-auth0-identity.md);
  - 2.0 plan §3 and §5, 2.7a §4;
  - D-164 (one person = one account), D-167 (Google for guests only), D-378…D-390 (2.0-I6a).
- Tenant setup: [AUTH0-SETUP.md](AUTH0-SETUP.md). Security checks: [SECURITY-TESTS.md](SECURITY-TESTS.md) §4–§5. API: [api.md](../api.md) §3b.
- History: Phase 1 used a Keycloak realm `gh-guests` with a one-time set-password link (D-119…D-122). That was replaced in 2.0-I6a and removed in 2.0-I8a; old Keycloak test members can be moved with **Resend welcome** (D-397).

## 1. The member's journey
1. A Sales Executive registers the customer in the staff ERP, and an Admin or Manager verifies the payment ([membership.md](../../04-modules/membership.md)).
2. On verification, access-service asks **guest-service** for the member's account (`POST /internal/guests/provision`). guest-service:
   - finds or creates the account **by mobile number** in Auth0's WhatsApp-code connection `sms` (no password);
   - stores our ids in its `app_metadata`: `guest_id`, `member_email`, Member ID;
   - keeps its own `guest_account` row.
3. guest-service sends the **welcome email** through the resort SMTP (D-379). It holds the name, the **Member ID GRH-LM-####** and a **View my card** link to `/membership?login_hint=<mobile>`. It never holds a password or a code.
4. The link opens the website, which starts the Auth0 sign-in with the mobile already filled in:
   - Auth0 sends a **6-digit code on WhatsApp**, through the tenant's custom phone provider, the Action `phone-sender` (D-342, D-381, D-382);
   - the member types the code;
   - the website gets tokens and shows the **Loyalty card**.
5. **Later sign-ins:**
   - **Sign in** with the mobile number (WhatsApp code) or **Continue with Google**.
   - The website's "Create account" buttons open the same Auth0 page in sign-up mode (D-388).
   - A Google sign-in whose **verified** email equals the email stored on exactly one member is joined to that member's account (§3); otherwise it is a separate guest account.
6. In the ERP, the member's account status becomes "Customer has signed in" after the first visit to the member area (§5).

## 2. Pieces and where they live
| Piece | Where | What it does |
|---|---|---|
| App `guest-web` | `infra/auth0/tenant/tenant.yaml` | Website SPA: code + PKCE, no secret, audience `guest-api`. Callbacks only on the listed site roots (`AUTH0_GUEST_WEB_URLS`, `AUTH0_GUEST_WEB_ORIGINS`). Rotating refresh token, 30 days (Q-034) |
| Connection `sms` | same | Passwordless phone, 6-digit codes valid 5 minutes, brute-force protection on, self sign-up on (website guests) |
| Connection `google-oauth2` | same | Website only (D-167). Dev: Auth0's shared dev keys (D-381); the resort's own Google client before staging (Q-092) |
| Action `phone-sender` | `infra/auth0/tenant/actions/phone-sender` | Delivers the code. `AUTH0_PHONE_MODE=whatsapp` sends the Meta authentication template. **Dev: `mock`**: no message; the code is written to the Auth0 Action log, and mock mode is refused on any tenant but dev (D-382) |
| Action `guest-login` | `infra/auth0/tenant/actions/guest-login` | Website logins: only `sms` or Google; Google → member linking (§3); claims `https://goldenhills/guest_id`, `…/phone`, `…/email`, `…/email_verified`, names, `…/sid` |
| App `guest-linking` | tenant.yaml | Used only by `guest-login` to find and link members (`read:users`, `update:users`); its secret is an Action secret filled at deploy |
| guest-service | `services/guest-service` (:8092, `guest_db`) | `/internal/guests/provision` and `/internal/guests/{id}/resend` (access-service only), `GET /api/v1/portal/me` (the signed-in guest) |
| access-service | `membership` package | After verify: provision + welcome; `POST /api/v1/admin/memberships/{id}/resend-welcome`; `GET /api/v1/portal/membership/me` (the member's own card) |
| Website | `landing-page/src/app/guest-auth.ts`, `guest-session.ts`, `portal-client.ts` | `@auth0/auth0-spa-js`, tokens in memory; the page to return to travels in `appState` |

## 3. One person, one account (Google linking, D-164)
- **Google with a verified email** that equals `member_email` on **exactly one** member: Auth0 links the Google identity to the member's phone account. From then on, Google and the WhatsApp code both sign in the same member.
- **Unverified email, no match, or more than one match:** no guess and no link. The person is an ordinary Google guest with their own `guest_account` row.
- **Linking failed** (Auth0 error): the guest still signs in, as a separate account.
- If a member's email is already on another guest row (e.g. an unlinked Google guest), the member is created without the email on its row. Google joins the member at the next verified sign-in (D-385). Open follow-up: Q-208.

## 4. Security rules
- **Separate audiences and apps.**
  - Member/guest tokens: audience `guest-api` from app `guest-web`.
  - Staff tokens: `erp-api` from `erp-web`.
  - Every service checks audience **and** `azp`, so a token from the wrong app gets 401 (D-369).
- **The website may use only `sms` and Google; the staff app only `staff-db`.** `scripts/connections.mjs` enforces this after every deploy, because Auth0 switches new connections on for every app by itself. The tenant-rule test and `npm run drift` catch a hand edit.
- **guest-service `/internal/**`:** only access-service's machine token, with aud `erp-api`, its own `azp` and permission `guests.provision`. The gateway doesn't route `/internal`.
- **No id in the path:** `/portal/me` and `/portal/membership/me` read the caller from the token (`guest_id` claim), so a member can only see their own data.
- **A failed identity call or email never undoes a verification.** The membership stays ACTIVE with `account_status = INVITE_FAILED`, and **Resend welcome email** in the verification queue fixes it.
- **Codes:**
  - valid 5 minutes;
  - brute-force protection on the connection;
  - the dev mock sender writes codes only to the dev tenant's Action log, with the number masked.
- **Never stored:** codes, tokens, passwords. guest_db and access_db hold ids, status and the sign-in record only (D-128).

## 5. Status in the ERP (access_db `resort_member.account_status`)
| Value | Meaning | Shown in the ERP |
|---|---|---|
| (none) | Not verified yet | "Not created yet" |
| `INVITE_SENT` | Account created, welcome email sent | "Welcome email sent" |
| `INVITE_FAILED` | guest-service, Auth0 or SMTP failed | "Welcome email failed — resend it" + button |
| `ACTIVE` | The member opened their card (first `/portal/membership/me` call; audit `MEMBER_PORTAL_FIRST_SIGN_IN`) | "Customer has signed in" |

guest-service also records each sign-in once per Auth0 session (the `sid` claim) with an audit entry (D-128).

## 6. Configuration (`ERP_DEV/.env`, names only)
| Name | Used by | Meaning |
|---|---|---|
| `AUTH0_DOMAIN` | all | Tenant domain |
| `AUTH0_GUEST_WEB_CLIENT_ID` | guest-service, access-service (allowed `azp`), website (`NEXT_PUBLIC_AUTH0_CLIENT_ID`) | Website app id |
| `AUTH0_GUEST_SVC_CLIENT_ID` / `AUTH0_GUEST_SVC_CLIENT_SECRET` | guest-service | Its Management API app |
| `AUTH0_ACCESS_SVC_CLIENT_ID` | guest-service | Allowed caller of `/internal` |
| `AUTH0_GUEST_WEB_URLS`, `AUTH0_GUEST_WEB_ORIGINS` | `npm run deploy` | Website callbacks and origins (dev defaults: localhost:3000 and :8088) |
| `AUTH0_PHONE_MODE` and `WHATSAPP_*` | `npm run deploy` | `mock` (dev) or `whatsapp` with the Meta values (Q-202) |
| `LANDING_PUBLIC_URL` | guest-service | Website origin for the "View my card" link |
| `GUEST_DB_PASSWORD`, `SMTP_*` | guest-service | Database and welcome email |
| `GUEST_SERVICE_URL` | access-service | Default `http://localhost:8092` |

## 7. Staying signed in
| What | How |
|---|---|
| Lifetime | Rotating refresh token: 30 days idle and at most 30 days (Q-034 placeholder) |
| Tokens | In memory only. After a reload, the website asks Auth0 silently; if the browser blocks that (no custom login domain yet, Q-091), the visitor presses **Sign in** once and Auth0 signs them in without a new code |
| Slow or unreachable Auth0 | After 8 s the visitor is treated as signed out; pages never wait forever |
| Where codes are typed | Only on Auth0's pages. No password grant anywhere |

## 8. In development: getting the WhatsApp code
With `AUTH0_PHONE_MODE=mock` on the dev tenant, no WhatsApp message is sent. The code is in the `phone-sender` Action's log on the dev tenant (Auth0 dashboard, the Action's real-time logs): the line `DEV ONLY (mock sender) … code ######`. Reading it there hasn't been tried end to end yet: the full member test from I6a is still open. Real WhatsApp delivery needs the client's sender number and an approved authentication template (Q-202, 2.0-I6b).
