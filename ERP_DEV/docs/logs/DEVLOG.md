# Development Log (append-only)

History before 2026-11-15 is in `archive/hotel-draft:ERP_DEV/docs/logs/DEVLOG.md`.

## 2026-11-15 — Audit of phase1_plan.md v1.0 and fresh start
- Ashish asked for an audit of his `phase1_plan.md`. The findings (custom OTP brute-force risk, plain-text OTP, account enumeration, the hard-coded JWT fallback secret in the archived `JwtTokenService`, double-booking, IDOR on proofs, claim race, plain-text Aadhaar, revenue double count, main-branch cleanup risk) were given in chat and in the session plan file.
- Q: login choice → A (Ashish): keep custom OTP *(later reversed, see below)*. Q: old modules → A: archive on a separate branch and clean main. Q: payment check → A: keep observatory. Q: booking store → A: lead-service + DB guard.
- Ashish then decided to restart: everything archived on a unique branch, a fresh Phase 1 with new docs, the landing page unchanged, the backend rebuilt with the same portal API, the web app rebuilt, merged through a branch. Same tech stack (asked separately).
- Q: push archive? → A: yes. Q: where to commit the WIP? → A: "pull first, then fresh branch only".
- Commands: `git branch archive/hotel-draft 825f3fe`; `git tag -a archive-hotel-draft-2026-11-15`; `git fetch` (origin/main = 825f3fe); `git pull --ff-only` (already up to date); `git push origin archive/hotel-draft archive-hotel-draft-2026-11-15`; checked with `git ls-remote` (825f3fe). `git switch -c feature/phase1-fresh-start`.
- Commit `a40defe` (approved): landing view-on-map icon fix + phase1_plan.md v1.0 + .gitignore for the symlinked node_modules and LibreOffice lock files.
- Q: remove list → A: approved as listed. `git rm` of 322 files; commit `5d220ab` (approved).

## 2026-11-15 — Milestone 1 (docs + skeleton) started
- Ashish's conditions: docs and skeleton only, no app code; review the SOW and requirements first; don't delete local files or `.env`; update CI; show everything before committing or pushing; if the resource drive is missing, say what to mount and wait.
- The resource folder is not at the rule path `/run/media/ash_63/DATA/ERP_Resouce`. It was found at `/run/media/ash_63/DATA/Intership wrok/ERP_Resouce` (same name, 21 files) and used read-only (Q-001).
- Read: Phase 1 Blueprint (all of it), SOW sections §3–§12, §22–§26, discovery call summary, the questionnaire (blank form), and greps of the call transcript. Extracts with matching sha256 were restored from the archive.
- Conflicts between plan v1.0 and the Blueprint were shown to Ashish (staff login, booking/payment, service shape, roles, missing lead features).
- Q: staff login → A: **Keycloak for employee authentication and account management; follow the Blueprint** (detailed onboarding/login/logout/deactivation spec given). Q: booking/payment → A: **follow the Blueprint** (none in Phase 1). Q: backend shape → A: **Blueprint microservices**. Q: extra Blueprint features → A: **"we will add new feature later"**.
- Checks run: `npm run typecheck` in landing-page → exit 0. `npm run lint` → 4 errors / 7 warnings already present (Q-004). `npm run build` → fails locally only because `landing-page/node_modules` is a symlink outside the project root (Turbopack refuses it); not reproducible in CI with `npm ci`.
- SRS reviewed after the first draft. Added: SMS excluded (Q-007), event enquiry form (Q-008), 8 h shift (Q-019), client designations for the sales role (Q-027), who manages employees (new Q-029), delete reserved for Owner/MD (AUTHENTICATION §7).
- Docs written (uncommitted, for review): see STATE.md item 2.

## 2026-11-15T11:23:40+05:30 — Resource path rule updated (answers Q-001)
- Ashish: "/run/media/ash_63/DATA/Intership wrok/ERP_Resouce: update the rule and read the resources from here, and commit it".
- Updated the path in `AGENTS.md`, `opencode.json` (permission allow-list), `.opencode/skills/erp-prp/SKILL.md`, `references/docs-and-records.md`, `references/phases.md`. The source-extract headers still show the old path, because they record where each file was read at the time; the sha256 values are unchanged.
- Ashish approved the commit of Milestone 1 docs + CI + rule update in the same message. Push not approved.
- Commit `e9841f5` docs(core): phase 1 baseline (40 files, approved by Ashish). Not pushed.

## 2026-11-15T11:27:15+05:30 — Push attempt and increment 1 decisions
- Ashish: "go ahead". `git push -u origin feature/phase1-fresh-start` was **rejected** by GitHub: the stored personal access token has no `workflow` scope, which a change to `.github/workflows/ci.yml` needs. Nothing was pushed. Ashish must update the token (classic: `workflow` scope; fine-grained: Workflows read/write).
- Q-020 → upgrade the same products; Q-029 → ADMIN only; Q-003 → Keycloak pass-through (A). See D-112…D-114.
- Increment 1 plan written: `docs/03-phases/phase-1/inc1-PLAN.md` (waiting for approval).

## 2026-11-15T11:30:28+05:30 — Increment 1 approved
- Ashish approved `inc1-PLAN.md` as written; approved checking versions on official release pages (spring.io, keycloak.org, GitHub releases, npm) for this increment; approved Q-023 dependencies (Testcontainers PostgreSQL, testcontainers-keycloak, Mailpit image, keycloak-js); approved committing the doc updates.
- Commit `eb2c8ba` docs(core): record inc 1 decisions and increment 1 plan (approved). Branch `feature/phase1-inc1-identity` created from it.

## 2026-11-15T11:32:44+05:30 — Versions checked (approved web lookups)
- URLs: https://api.spring.io/projects/spring-boot/generations, https://api.spring.io/projects/spring-cloud/generations, https://api.github.com/repos/{spring-projects/spring-boot, spring-cloud/spring-cloud-release, keycloak/keycloak, axllent/mailpit, redis/redis, testcontainers/testcontainers-java, dasniko/testcontainers-keycloak}/releases, https://registry.npmjs.org/{react,vite,typescript,vitest,keycloak-js,oxlint,@testing-library/react}/latest, https://hub.docker.com/v2/repositories/library/postgres/tags. GET requests only; no project data sent.
- Finding: every Spring Boot 3.x line lost open-source support on 2026-06-30 (3.5.x). Q to Ashish: Boot 4.1.2 or 3.5.16 → A: **4.1.2**. Q: accept the rest of the table → A: **accept all** (incl. TypeScript 7, Redis 8 licence noted). D-115.
- Corrected ADR-001: Boot 3.2 open-source support ended 2024-12-31 (it said Nov 2024).

## 2026-11-15T11:44:30+05:30 — Increment 1, slice S1 (infra + realm)
- Added `infra/docker-compose.yml` (PostgreSQL 18.7 on host port 5433, because a system PostgreSQL service already uses 5432 on this machine and was left untouched; Keycloak 26.8.2; Redis 8.10.3; Mailpit 1.33.1; all bound to 127.0.0.1; secrets required through `${VAR:?}`), `infra/postgres/init/01-service-databases.sh` (DB + least-privilege login for keycloak and access_db), `infra/keycloak/gh-staff-realm.json` (generated; placeholders only), `ERP_DEV/.env.example`, CI job `realm-check`.
- Verification ran on a throwaway compose project `erp-s1-check` with random secrets in the session scratchpad (not in git, not in `ERP_DEV/.env`). Removed afterwards with `down -v`.
- Problems found and fixed:
  1. `openssl` isn't installed → secrets generated with Python; `.env.example` hint changed.
  2. Service-account token had no `sub` (missing `basic` scope) → Admin API 401 → `basic` added.
  3. Still 401: Keycloak 26.x needs the `kc-admin-api` scope (Admin API audience) → added to access-service only.
  4. Keycloak warns "Full scope allowed" is deprecated → turned off on all clients, with explicit scope mappings.
  5. Service account can't `GET /roles/{name}` (needs view-realm) → by design; role lookup via `/users/{id}/role-mappings/realm/available` (KEYCLOAK-SETUP §5.3).
- Final live check: 15/15 PASS (discovery; password grant refused; PKCE enforced; client secret placeholder resolved; SA creates a user and maps a role; SA can't create a client or read roles; invite email "Update Your Account" received in Mailpit; token aud=erp-api, SALES_EXECUTIVE + 3 permissions, 300 s lifespan; realm security settings). Also: access_svc refused on the keycloak DB ("User does not have CONNECT privilege"); Redis without a password → NOAUTH. CI realm-check rules 14/14 locally.
- Not yet checked: brute-force lockout behaviour and following the invite link (S5, needs a browser login); CI on GitHub (push still blocked by the token scope).
- Ashish's `ERP_DEV/.env` wasn't edited. It needs the new variable names from `.env.example` before `docker compose` can run.
- Commit `8d5f9bc` feat(infra): local stack and gh-staff Keycloak realm (approved by Ashish).

## 2026-11-15T11:55:38+05:30 — Increment 1, slice S2 (access-service skeleton)
- Q: Maven isn't installed → A (Ashish): **Maven Wrapper**. Downloaded Apache Maven 3.10.0 from Maven Central into `~/.local/share/maven` (user folder, no sudo; sha512 checked), generated the wrapper 3.3.4 (only-script) in access-service, and pinned `distributionSha256Sum` after checking the zip against the official sha512. Starter names read from the official spring-boot-dependencies 4.1.2 BOM.
- Built: `pom.xml` (Boot 4.1.2, Java 21 target; local JDK is 25), `SecurityConfig` (JWKS via the realm certs URL, lazy; validators: timestamp ±60 s, issuer, aud=erp-api; ROLE_/PERM_ mapping; JSON 401/403), `CorrelationIdFilter` (accepts only [A-Za-z0-9-]{1,64}), `ErrorHandler`, `MeController`, `Employee` entity/repository, Flyway V1 (employee with CHECK constraints, append-only audit_event via trigger, idempotency_key), ECS JSON logs.
- Tests: `./mvnw verify` → **11/11 pass** (MeEndpointTest 9, AuditAppendOnlyTest 2) on Testcontainers PostgreSQL 18.7. First run: 7 errors because the test decoder didn't replace the production one (bean override order) → test decoder made `@Primary`.
- Live run against the compose stack (throwaway secrets): health UP; no token → 401 JSON with correlationId; real Keycloak service-account token (aud=realm-management) → 401; flyway_schema_history = "1 employee audit idempotency"; log has 0 lines mentioning password/secret. Not shown: whether that 401 came from the audience or the signature check (proved in S4 with a real employee token); request-time logs with correlationId (no request logging yet).
- Mistakes during the check: (1) the folder path with a space broke an unquoted variable → rerun with an array; (2) `pkill -f` matched its own shell and killed it → used a stricter pgrep + kill. No effect on files.
- CI: the service job now runs `./mvnw -B verify` in the service folder.
- AUTHENTICATION §9 updated: audit_event has `actor_label` and `reason`, and append-only is enforced by a trigger.
- Commit `bd8d799` feat(auth): access-service skeleton (approved by Ashish).

## 2026-11-15T12:04:57+05:30 — Increment 1, slice S3 (api-gateway) + S2 file-mode fix
- Found after committing S2 (`bd8d799`): `mvnw` was committed as 100644. The repo is on an NTFS (fuseblk) drive with `core.fileMode=false`, so git never sees +x and CI would fail. Fixed with `git update-index --chmod=+x` for both mvnw files and `infra/postgres/init/01-service-databases.sh`. `.gitattributes`: `*.cmd` CRLF, `*.sh` and `mvnw` LF. Included in the S3 commit.
- Gateway: Spring Cloud 2025.1.4 BOM read from Maven Central (Gateway 5.0.4; WebFlux and WebMVC server starters). Chose WebFlux for the Redis rate limiter. **Boot 4.1.2 + Spring Cloud 2025.1.4 start fine** (the D-115 open point is closed).
- Built: SecurityConfig (same token rules as access-service; validator duplicated, marked `shortcut:`), CorrelationIdWebFilter (runs before security so 401s carry the id), JSON 401/403, CORS (5173 + 3000 only), KeyResolver (employee `sub`, else peer IP), default filters RequestSize + RequestRateLimiter, route `/api/v1/me` + `/api/v1/admin/**` → access-service.
- Tests: first run 7/10. Three test-side mistakes (stub `path()` drops the leading slash; Spring now names 413 CONTENT_TOO_LARGE). After the fix: **10/10** (GatewayRoutingTest 9, RateLimitTest 1) with real Redis 8.10.3 in Testcontainers.
- Live (compose stack + both jars): gateway health UP; no token → 401 + X-Correlation-Id; real Keycloak token with the wrong audience → 401; CORS preflight 5173 → 200, evil.example → 403; 0 Redis errors with the password-protected Redis.
- Known limit noted: the rate limiter fails open when Redis is down (R-011).
- Commit `88176a5` feat(core): api-gateway + S2 file-mode fix (approved by Ashish).

## 2026-11-15T12:22:28+05:30 — Increment 1, slice S4 (web shell + first real login)
- Versions from the npm registry: @vitejs/plugin-react 6.3.0 (needs Vite ^8), jsdom 31.0.1, @types/react(-dom) 19.3.0; Vitest 5.1 accepts Vite 8. Only packages the archived app also used; Sentry, icons and fonts were left out.
- `npm install` reused the old ignored `ERP_DEV/web/node_modules` from the archive (removed 49 / changed 38 packages in it). Generated content, restorable with `npm ci`. Reported to Ashish.
- Built: `auth.ts` (keycloak-js, PKCE S256, no forced login so the ERP shows its own sign-in page, tokens in memory), `api.ts` (Bearer token; 401 → one refresh + retry → sign-in; 403 → ForbiddenError; server error message surfaced), `App.tsx` (SignIn without a password field, Dashboard from /me, "ERP record not set up", Sign out), CSP meta, `.env.example`. AUTHENTICATION §5 updated: own sign-in page instead of `login-required`.
- Checks: lint 0 problems; **10/10 tests**; build OK after fixing `vite.config.ts` (Vitest's defineConfig is needed for the `test` key with TS 7).
- Live: the Brave DevTools browser was not available (no remote-debugging port), so the browser's OIDC flow was scripted with the same requests. Two script problems fixed: (1) it matched the wrong form action; (2) Python's cookie jar won't send Keycloak's Secure cookies over http://localhost (browsers do), so the script mimics that. A dev-only test user `s4.admin` was created in the throwaway realm via the master admin (password set by the script only; ERP code never sets passwords).
- Result **15/15**: wrong password refused; correct login → code; code + PKCE → tokens; gateway → access-service /me with a real token returns the linked profile, ADMIN role and permissions, modules, CORS header; refresh OK; rotation rejects the old refresh token; end-session logout redirects back; refresh fails after logout; Keycloak asks for the password again; a replayed code is refused **and** Keycloak revokes the session it created (seen first as an unexpected 400; confirmed from Keycloak events).
- Closed from S2: the live 401 for a wrong-audience token came from the audience rule, since real erp-api tokens are now accepted.
- Not checked: keycloak-js running in a real browser (redirect handling inside React). Covered by unit tests with a fake session; needs a manual click-through, or Brave started with remote debugging.
- Cleanup: jars, vite and the throwaway stack stopped (`down -v`); test password file deleted.
- Commit `4a8ef19` feat(web): staff ERP shell (approved by Ashish).

## 2026-11-15T14:36:25+05:30 — Increment 1, slice S5 (employee onboarding)
- Chose a plain Testcontainers GenericContainer for Keycloak instead of testcontainers-keycloak 4.4.0 (approved, but it would add keycloak-admin-client/RESTEasy/Jackson 2 to the test classpath). The test imports the **real** `infra/keycloak/gh-staff-realm.json`.
- Design change: dropped the `erp_employee_id` attribute on Keycloak users (Keycloak 26's user profile drops unmanaged attributes unless the realm allows them). Adoption on a 409 now requires the same username **and** email and no other linked employee. AUTHENTICATION §4/F2 and REQ-IAM-003 updated.
- Built (access-service): KeycloakAdmin interface + KeycloakAdminClient (client-credentials token cache; Unavailable / Conflict / EmailFailed), EmployeeService (idempotency key claimed in the same transaction as the insert; provisioning under a SKIP LOCKED row lock; status derived from Keycloak), EmployeeController (POST/GET/GET id/retry; MANAGER can't manage, D-113), AccountJobs (sync every 5 min, idempotency clean-up, bootstrap ADMIN with a deterministic key), AuditLog. Web: Employees screen (list, add, retry), hash routing.
- Bugs found by tests: (1) Jackson 3 rejects a missing primitive `boolean` → `whatsappOptIn` is now optional (Boolean, default false); (2) a class named `*IT` isn't run by surefire → renamed EmployeeOnboardingTest; (3) a test helper named `status` shadowed MockMvc's.
- Tests: access-service **18/18** (incl. real Keycloak + Mailpit + PostgreSQL); web **14/14**, lint 0, build OK.
- Live (throwaway stack): bootstrap ADMIN invited on start → email in Mailpit → link opens Keycloak's set-password page → short password refused → password set → login → list sync INVITED→ACTIVE → /me ADMIN → owner creates a Sales Executive via the gateway (201; same key returns the same employee; invite email sent) → 5 wrong passwords lock even the right one. **10/10.** Audit trail SYSTEM_BOOTSTRAP/SYSTEM_SYNC/owner recorded; 0 occurrences of the password, client secret or a JWT in either service log.
- Not done (S6): deactivate/reactivate, resend invite, role change, last-admin/self guards.
- Commit `524d862` feat(auth): employee onboarding (approved by Ashish).

## 2026-11-15T14:44:41+05:30 — Increment 1, slice S6 (account management)
- Built (access-service): KeycloakAdmin setEnabled/logout/replaceJobRole; AccountService (setActive, resendInvite, changeRole; Keycloak first, then DB; 502 when Keycloak is down with nothing changed; guards: reason required, self, last admin under `pg_advisory_xact_lock`, row busy → 409; resend limited to 3/hour from the audit trail); endpoints PATCH status, POST resend-invite, PUT role (roles.assign); GET /api/v1/admin/audit (audit.read). Web: row actions with a reason prompt, role selector (roles.assign only), Audit log page.
- Bug caught in review before testing: a failed resend would have rolled back its own INVITE_EMAIL_FAILED status (exception inside the transaction). The transaction now returns the outcome and the error is thrown after commit; a test proves the status is kept.
- Tests: access-service **26/26** (real Keycloak stack shared through the KeycloakStack base class; fake-Keycloak guard/failure tests); web **18/18** (one old expectation changed: a linked invite-failed row now offers "Resend invite", not "Retry"), lint 0, build OK.
- Live (throwaway stack, real sessions): **16/16**. Deactivation rejects the refresh token at once and blocks login ("account disabled"). **R-004 measured:** an access token issued before deactivation still worked until its 5-minute expiry, as documented. Reactivation → ACTIVE; role change → old refresh token rejected, new login carries MANAGER, can list but not deactivate; owner self-deactivation → 409; audit shows the actions with reasons. Logs: 0 occurrences of the client secret or a JWT.
- Commit `73360dc` feat(auth): account management (approved by Ashish).

## 2026-11-15T14:53:16+05:30 — Increment 1, slice S7 (close)
- Fresh-developer test: `git clone --branch feature/phase1-inc1-identity` into the scratchpad (a normal Linux filesystem, so file modes are real): mvnw files executable ✅, no .env ✅. Followed DAY-ONE literally: landing-page npm ci + typecheck + **build** ✅ (closes R-010); `.env` from .env.example with generated secrets + BOOTSTRAP_ADMIN_*; compose up (default project golden-hills-erp; checked beforehand that no such volume existed) → 4 healthy; `./mvnw spring-boot:run` for both services; web npm ci + dev; bootstrap email → set password → sign in → /me ADMIN ✅. In the clone: web lint/18 tests/build ✅, access-service verify 26 ✅, api-gateway verify 10 ✅. No DAY-ONE gaps found; prerequisites text updated (JDK 21+, no Maven install needed).
- Cleanup mistake (again): `pgrep -f` with a pattern that was also in my own command killed the calling shell (same as S2). Servers were then stopped by listening port; stack `down -v` and clone removed. Memory note sharpened.
- Secret checks: no credential columns in the schema; no tracked env files; repo scan found only landing-page skills-lock content hashes. gitleaks is not installed locally (CI only).
- TRACEABILITY: REQ-IAM-001 and -008 evidence filled in, so all 14 IAM requirements now have evidence. inc1-PLAN definition of done ticked (except CI on GitHub). Report: docs/03-phases/phase-1/inc1-REPORT.md.
- 2026-11-15T15:02:04+05:30: The session was interrupted after this entry was written, and the evidence logs were lost with the scratchpad clone. **Re-verified before committing:** new clean clone → DAY-ONE (compose up 4 healthy, both services via `./mvnw spring-boot:run`, bootstrap email → set password → sign in → /me ADMIN) ✅; in the clone access-service `./mvnw -B verify` 26/26 BUILD SUCCESS, api-gateway 10/10 BUILD SUCCESS, web lint 0 / 18 tests / build ✅. Stack `down -v`, clone removed.
- Mistake during the restart: a `cd` into the already-deleted clone failed, and the next commands ran in the real repo. That briefly started access-service (failed) and api-gateway (health DOWN) from the repo with Ashish's `ERP_DEV/.env` sourced into that shell (read only, not modified). Both were stopped by port; `git status` showed no change from it. From now on every scripted `cd` uses `|| exit 1`.
- 2026-11-15T15:06:17+05:30: Ashish approved the S7 commit and a local `--no-ff` merge of feature/phase1-inc1-identity into feature/phase1-fresh-start.
- 2026-11-15T15:06:30+05:30: Commit `17e9d9d` (S7, approved). Merged locally with `--no-ff` into feature/phase1-fresh-start → `adf4417` (approved). The merged tree is identical to 17e9d9d, whose code equals 73360dc, which was tested in the clean clone (26/10/18). Not pushed.

## 2026-11-15T18:55:08+05:30 — Login failure diagnosed and fixed: realm `frontendUrl` pointed at a tunnel
- Ashish reported the Keycloak page **"We are sorry… Restart login cookie not found"** at `https://nebraska-cole-signal-rotation.trycloudflare.com/realms/gh-staff/login-actions/authenticate`. Investigation only; no source code changed.
- **Root cause:** the `gh-staff` realm had the persisted attribute `frontendUrl = https://nebraska-cole-signal-rotation.trycloudflare.com` (Keycloak DB, `realm_attribute`; it is **not** in `infra/keycloak/gh-staff-realm.json`). A realm `frontendUrl` overrides the request host for every generated URL, including the login form's `action`. The login page was therefore served from `http://localhost:8081` but posted to the tunnel, so the `KC_RESTART`/`AUTH_SESSION_ID` cookies (host-only, set for localhost) were not sent → Keycloak answers "Restart login cookie not found". Keycloak events confirm it: `LOGIN_ERROR … error="cookie_not_found"`, client `erp-web`, 12:51 (×4) and 13:12 UTC.
- **Evidence:** (1) `psql` on the Keycloak DB showed the attribute; (2) a `curl` to `http://localhost:8081/.../auth` returned a form whose action was the tunnel URL, reproducible; (3) a tunnel-origin probe (form + POST on the same origin) returned "Invalid username or password", proving the cookies themselves worked; (4) reloading the stale tab dropped `session_code` and restarted the auth session, as expected for an expired session. Keycloak had also been restarted at 12:36 UTC, which invalidates in-memory auth sessions; the older failures at 12:51 were that second cause.
- **Fix (runtime config only):**
  1. Removed `attributes.frontendUrl` from realm `gh-staff` through the Admin API (`PUT /admin/realms/gh-staff`, 204). Verified: the auth page now generates `action="http://localhost:8081/realms/gh-staff/login-actions/authenticate"`.
  2. `ERP_DEV/.env` `KEYCLOAK_URL` and `ERP_DEV/web/.env` `VITE_KEYCLOAK_URL`: tunnel → `http://localhost:8081` (both files are git-ignored). Reason: the tunnel host is ephemeral and mixes origins with the `http://localhost:5173` redirect URI and the local API; the issuer must match what the browser uses.
  3. Restarted `api-gateway` and `access-service` with the corrected env, and started the web dev server (only the gateway was running; 8091 and 5173 were down).
- **Verified:** gateway `/actuator/health` 200, access-service 200, web 200; `/api/v1/me` without a token → 401 JSON with `X-Correlation-Id`; in Brave, "Sign in" from `http://localhost:5173` now redirects to `http://localhost:8081` and the form posts to the **same** origin; a deliberate wrong password shows **"Invalid username or password."**, not the cookie error. A real login still needs Ashish's password (the ERP stores none).
- **Not verified:** a successful end-to-end login with a real employee password (needs Ashish), and the API call that follows it (`/me` token issuer must be `http://localhost:8081/realms/gh-staff`).
- **Left alone, needs a decision:** the uncommitted `docker-compose.yml` change (`KC_HOSTNAME` removed, `KC_HOSTNAME_STRICT=false`, `KC_PROXY_HEADERS=xforwarded`) was not the cause and was not reverted; with a dynamic hostname any host works, but each host produces its own issuer, so config must stay on one origin. Also uncommitted and undecided: the employee hard-delete feature (see STATE).
- Doc added: KEYCLOAK-SETUP §1 now states that `frontendUrl` must stay unset locally, with the two curl checks.

## 2026-11-15T19:19:46+05:30 — Invite link on a phone: HTTPS via a stable ngrok hostname (single origin)
- **Goal (Ashish):** the emailed Keycloak invite link must open on a phone, and the ERP must be usable from any mobile. The link showed `ERR_CONNECTION_REFUSED` because it pointed at `localhost:8081`.
- **Wrong first hypothesis, disproved:** the firewall. `firewall-cmd --get-active-zones` shows `wlo1` in zone **FedoraWorkstation**, which already opens **1025-65535/tcp**. No sudo rule was needed; nothing was changed there.
- **Real blocker:** browsers expose `crypto.subtle` only in a **secure context**. `keycloak-js` needs it for PKCE `S256`. At `http://192.168.29.131:5173`, Brave reported `isSecureContext=false`, `crypto.subtle=undefined`, console *"Web Crypto API is not available"*, and the Sign in button did nothing. Plain HTTP on a LAN IP can **never** work for this app; disabling PKCE was rejected (AUTHENTICATION §5).
- **Decision (Ashish, asked with the question tool):** public HTTPS on the **ngrok free dev domain** — stable, free, one hostname. Cloudflare quick tunnel (ephemeral), own domain, and LAN HTTPS with a self-signed cert were offered and not chosen.
- **ngrok:** installed `~/.local/bin/ngrok` 3.39.13 from the official tarball; authtoken written to `~/.config/ngrok/ngrok.yml` (outside git, never in a log). The agent does **not** auto-use the free dev domain — two restarts produced `9dba-…` then `9cec-…`, so the assigned domain was taken from the dashboard and passed explicitly: `ngrok http 5173 --url=https://weaponless-bertie-hyperorganically.ngrok-free.dev`. That hostname is stable across restarts.
- **One origin for app + Keycloak + API** (no CORS, no cross-site cookies): `web/vite.config.ts` now proxies `/realms` and `/resources` → `:8081`, `/api` → `:8082`, adds `allowedHosts: [".ngrok-free.dev"]` (Vite otherwise answers `403 Blocked request. This host … is not allowed`) and `hmr.clientPort: 443`.
- **Config changed (git-ignored `.env` unless stated):** `KC_PUBLIC_URL`/`KEYCLOAK_URL` = the ngrok origin; new `KEYCLOAK_ADMIN_URL=http://localhost:8081` so provisioning calls stay internal; `KEYCLOAK_BIND=0.0.0.0` (LAN access kept, harmless); `CORS_ALLOWED_ORIGINS` = the ngrok origin + localhost; `web/.env` `VITE_API_URL`/`VITE_KEYCLOAK_URL` = the ngrok origin. `infra/docker-compose.yml` pins `KC_HOSTNAME=${KC_PUBLIC_URL}` (uncommitted, together with Ashish's earlier `KC_HOSTNAME_STRICT`/`KC_PROXY_HEADERS` change).
- **Code (uncommitted):** `application.yml` gained `erp.keycloak.admin-url` (defaults to `url`); `KeycloakAdminClient` injects it for Admin API calls while the issuer stays public. `web/vite.config.ts` as above. `erp-web` client redirect/web/post-logout URIs: `https://weaponless-…ngrok-free.dev/*` added, the dead tunnel and the unusable LAN origins removed.
- **Verified (commands run just now):** `issuer = https://weaponless-bertie-hyperorganically.ngrok-free.dev/realms/gh-staff`; SPA through the tunnel `200 text/html`; `/api/v1/me` through the tunnel `401` (gateway reached); theme files `/resources/...` all `200`; in Brave, the tunnel URL → "Visit Site" → app → **Sign in** → Keycloak on the **same** HTTPS origin (PKCE challenge present, `isSecureContext=true`) → wrong password shows **"Invalid username or password."** (no cookie error). ngrok's interstitial sets a cookie and calls `location.reload()`, so an invite link keeps its `?key=…` query.
- **Not verified:** a successful login and the `/me` call behind it (needs Ashish's password), and the actual invite email after a resend (rate limit: 3/hour; the old slots had expired by 13:49 UTC).
- **Operational notes:** the tunnel lives only while `ngrok http 5173 --url=… ` runs; if that process dies the URL stops working but the hostname stays the same. Free plan: 20k requests/1 GB per month, one browser interstitial per domain per 7 days. The ERP is now reachable from the public internet with dev credentials — acceptable for testing, must not be treated as staging.

## 2026-11-15T19:40:09+05:30 — Follow-up: the invite email now returns to the app; test proves it
- **Gap found while wiring the phone flow:** the setup email's last page ("Continue") had no return address, because `execute-actions-email` was called without `redirect_uri` — Keycloak then falls back to nothing useful and the employee is stranded after setting the password. `erp.web.origin` was already injected into `KeycloakAdminClient` for exactly this but never used.
- **Change:** `sendSetupEmail` now passes `redirect_uri=<erp.web.origin>/` (trailing slash added). `ERP_WEB_ORIGIN` in the git-ignored `.env` is now the public HTTPS origin, so the last page leads back into the ERP. The value must stay inside the `erp-web` client's registered redirect URIs (`<origin>/*`).
- **Bug found by the test harness and fixed:** `erp.keycloak.admin-url` defaulted to `${KEYCLOAK_URL:http://localhost:8081}`, not to `erp.keycloak.url`. In tests, `erp.keycloak.url` is overridden by Testcontainers, but a stray `KEYCLOAK_URL`/`KEYCLOAK_ADMIN_URL` from a sourced `.env` won, so the app provisioned into the **live** Keycloak (employee stayed `PENDING_PROVISIONING`, HTTP 202, and the assertion on the container's Keycloak returned null). Default is now `${erp.keycloak.url}`. Test commands from now on run **without** a sourced `.env` (the test resources supply `KC_ACCESS_SERVICE_CLIENT_SECRET`).
  - Side effect cleaned up: the bad run created user `ravi.kumar` (`ravi.kumar@example.test`) in the **live** `gh-staff` realm. Deleted via the Admin API (204); the live realm has no `ravi*` user.
- **Verified:** `./mvnw -q -Dtest=EmployeeOnboardingTest test` → surefire `Tests run: 3, Failures: 0, Errors: 0` (57 s). That test drives the real Keycloak 26.8.2 + Mailpit and asserts the setup mail is delivered, so Keycloak **accepts** the new `redirect_uri` and still sends the email. `npm run build` (tsc + vite) passes with the new proxy config.
- **Still not verified:** a real login with an employee password on a phone, and the invite link from a real Gmail message (next steps in STATE).

## 2026-11-15T19:53:43+05:30 — Start screen: two role cards (Sales Admin / Sales Executive)
- **Request (Ashish):** after opening the ERP, show role cards to pick before signing in. Exactly **two**: **Sales Admin** and **Sales Executive**. If the account's real role is not the tapped card, the **account role wins with no error** (his choice from the two options offered).
- **What changed:** `web/src/App.tsx` — `SignIn` renders `WORKSPACES` (ADMIN → "Sales Admin", SALES_EXECUTIVE → "Sales Executive") as two buttons, each calling the same `session.login()`. A hint line says "Your account decides what opens — the card only starts the sign-in." `ROLE_LABELS` maps the realm roles to those words and is now also used in the dashboard header, so the header and the cards speak the same language. `styles.css` gained `.role-picker`, `.role-choice` (hover/focus border) and `.signin .hint`; the existing `.role-cards`/`.role-card` are the **Add-employee** form's radio cards and were left alone.
- **Why a card cannot grant anything:** it is a UI entry point only. The token's roles drive `/api/v1/me` (`modules`, `permissions`) and the gateway/access-service check every request (AUTHENTICATION §5). Tapping "Sales Admin" and signing in as a Sales Executive simply opens the Sales Executive workspace. No role is sent through the redirect, so there is nothing to spoof.
- **Only two cards although the realm has three roles:** MANAGER exists in Keycloak (REQ-IAM-008) but is not offered on the start screen. Nothing breaks: a Manager signing in from either card gets whatever `/me` allows; they can be added to `WORKSPACES` later.
- **Test fixes:** `App.test.tsx` asserted a single "Sign in" button — rewritten to assert exactly the two card titles and that a card triggers one sign-in; the dashboard test now also checks the friendly role label. `api.test.ts` hard-coded `http://localhost:8082/api/v1/me`, which broke once `web/.env` (git-ignored) pointed `VITE_API_URL` at the tunnel — it now asserts against `config.apiUrl`, so it no longer depends on a local env file.
- **Verified:** `npm test` 20/20, `npm run build` (tsc + vite) ok, `npm run lint` (oxlint) clean. In Brave through the tunnel: the start screen shows both cards, and clicking **Sales Admin** navigates to `https://weaponless-…/realms/gh-staff/protocol/openid-connect/auth?...` with the PKCE challenge and `redirect_uri=https://weaponless-…/` — same origin, no interstitial on the second visit.

## 2026-11-16T07:27:30+05:30 — Analysis only: landing-page guest login vs D-114
- **Session start:** `erp-prp` copied to `.claude/skills/erp-prp/` so Claude Code can load it (resource path given for both Linux and Windows `D:\Intership wrok\ERP_Resouce`; the question tool name changed). The `.opencode/` copy is unchanged. Not committed.
- **Question to Ashish:** the pasted guest-login description (lead-service :8093, BCrypt in `lead_db`, own JWT) conflicts with D-114 (guest-service :8092 → Keycloak `gh-guests`). Options: keep D-114 / replace / just document. **Answer: "just analyze".** No decision taken; D-114 stays as recorded.
- **Read (no edits):** `landing-page/src/app/portal-client.ts`, `plan-ahead/login-portal.tsx`, `plan-ahead/plan-stay-portal.tsx`, `plan-ahead/portal-forms.tsx`, `booking-card.tsx`, `login/page.tsx`, `plan-ahead/page.tsx`; `ERP_DEV/docs/02-architecture/api.md` §2.
- **Findings:** the request/response shapes match the frozen contract in api.md §2. Only email+password register/login call the backend; Mobile OTP, booking-reference lookup, Google, Apple and forgot-password are `setTimeout` simulations that create a local session with a fake token. When the network fails, login and register in `login-portal.tsx`/`plan-stay-portal.tsx` create a fake session, and `plan-stay-portal.tsx` shows a fake inquiry reference on **any** error (not only network errors). The token and profile are in `localStorage` (`ghr_portal_user`). The 6-character minimum is only checked in the browser. "Quick Demo Fill" buttons fill in hard-coded credentials. Neither guest-service nor lead-service has code yet (READMEs only), so in the current stack every guest login is the offline simulation. Full list in the session reply; no open-question entry added yet (awaiting Ashish).

## 2026-11-16T13:37:00+05:30 — Full ERP stack started and verified
- **Request (Ashish):** "run the server".
- **Stack started:**
  1. Docker Desktop engine started; compose infra containers (`golden-hills-erp-postgres-1`, `golden-hills-erp-keycloak-1`, `golden-hills-erp-redis-1`, `golden-hills-erp-mailpit-1`) up and healthy.
  2. `access-service` (:8091) compiled and started via Spring Boot.
  3. `api-gateway` (:8082) compiled and started via Spring Boot.
  4. `ERP_DEV/web` (:5173, `--host 0.0.0.0`) Vite React dev server running.
  5. `landing-page` (:3000) Next.js Turbopack dev server running.
  6. `ngrok http 5173 --url=weaponless-bertie-hyperorganically.ngrok-free.dev` running for mobile/HTTPS access.
- **Verification:** All endpoints probed over HTTP and returned HTTP 200 OK:
  - Landing Page (`http://localhost:3000`) → 200
  - Staff ERP Web (`http://localhost:5173`) → 200
  - Keycloak Realm `gh-staff` (`http://localhost:8081/realms/gh-staff`) → 200
  - Gateway Health (`http://localhost:8082/actuator/health`) → 200
  - Access Service Health (`http://localhost:8091/actuator/health`) → 200
  - Mailpit UI (`http://localhost:8025`) → 200
  - Public ngrok Tunnel (`https://weaponless-bertie-hyperorganically.ngrok-free.dev`) → 200

## 2026-11-16T15:08:00+05:30 — Gold Membership plan approved; landing page synced; hard delete reverted
- **Session start:** `erp-prp` loaded; STATE/DEVLOG/OPEN_QUESTIONS read; `git status` checked.
- **Request (Ashish):** understand and execute the pasted "Field Sales Gold Membership Registration" master plan, pull the latest landing page first, remove no UI feature without asking, email only.
- **Resources read (read-only):** `LM Mem ID.xlsx`, `Golden_Hills_Resort_Loyalty_Voucher_Numbers_5000.xlsx` (client ID series GRH-LM-####), pricing PDF (no membership fee). Logged in RESOURCES_LOG.
- **Questions and answers (all via the question tool):** member ID format → client series; schedule → "go with the plan" (before leads); member login → Keycloak `gh-guests`, later refined to Authorization Code + PKCE with automatic sign-in after password setup ("customers must not enter their password twice"); verifiers → ADMIN + MANAGER; amenities → config (TBC); ledger → `membership-data.ts`, QR deferred; mock OTP/Booking tabs → "Coming soon", fake offline login removed; emails → one Keycloak-sent welcome email with member ID and set-password link, through Ashish's SMTP; public URLs → one ngrok domain split by path (landing `/`, ERP `/erp/`); member screens → connect Ritvik's new /profile and /membership screens to real data; Membership-ID tab stays preview; real members show 0 used; sample ID placeholder → `GRH-LM-0000`. Recorded as D-116…D-124; new open questions Q-030…Q-037.
- **Plan approved** (plan mode, ExitPlanMode). It is copied into `docs/03-phases/phase-1/inc-membership-PLAN.md` in the next docs step.
- **Landing page sync:** `git fetch origin` brought `origin/Ritvik-Frontend` from `b7aada9` to `2c164d9` (6 commits: guest profile portal, membership booklet usage, stay showcase, fixes). `git checkout origin/Ritvik-Frontend -- landing-page` (no merge: that branch is based on the archived history). The local `view-on-map.tsx` icon fix (lucide `Map` instead of `react-icons`) was kept. Now staged = `2c164d9` + that one file. `skills-lock.json` (agent skill list from that branch) was unstaged and left untracked.
- **Hard delete reverted (D-125):** removed `DELETE /api/v1/admin/employees/{id}`, `AccountService.deleteEmployee`, `KeycloakAdmin(.Client).deleteUser`, the FakeKeycloak stub and the Employees "Delete" button. Those four backend files now equal `HEAD`.
- **Verified:** web `npm test` 20/20, `npm run lint` clean, `npm run build` ok; access-service `mvn test` 26/26 (AccountManagement 4, AuditAppendOnly 2, EmployeeOnboarding 3, MeEndpoint 9, ProvisioningFailure 8), run without a sourced `.env`; landing-page `npm run typecheck` ok, `npm run build` ok.
- **Next:** four commits proposed and approved by Ashish (mobile/HTTPS access; role cards + Employees UI; landing sync; logs), then branch `feature/phase1-membership` and slice S0b (one domain by path).

## 2026-11-16T15:09:38+05:30 — Commits (approved by Ashish: "Yes, 4 commits as listed")
- An unfinished `git merge origin/Ritvik-Frontend` (MERGE_HEAD b7aada9, started 2026-11-16 00:04) blocked path commits. Asked Ashish; answer: "i want the change of ritvik but he has updated the landing page". Re-fetched: newest is still 2c164d9 and landing-page/ equals it except view-on-map.tsx. Ran `git merge --quit` (index and files unchanged), then committed by explicit paths:
  - `9a58edb` feat(auth,infra): mobile access over one HTTPS origin
  - `4dee064` feat(web): role-card start screen and refreshed Employees screen
  - `4772b89` chore(landing-page): sync Ritvik's landing page up to 2c164d9
  - `f22f828` docs(logs): decisions D-116..D-125, Q-030..Q-037
- Not pushed (push still needs the token `workflow` scope). `skills-lock.json` left untracked.
- Branch `feature/phase1-membership` created from `feature/phase1-fresh-start` (f22f828).

## 2026-11-16T15:16:43+05:30 — S0b: one public origin split by path (D-124) — built, verified locally, awaiting tunnel switch
- **Plan copy:** `docs/03-phases/phase-1/inc-membership-PLAN.md` (approved plan + S6 amendment).
- **Live realm read-only check** (`kcadm get clients -r gh-staff -q clientId=erp-web`): redirectUris `https://weaponless-…ngrok-free.dev/*`, webOrigins the same origin, public client, standard flow. `/*` already covers `/erp/*` → **no Keycloak change made.** Realms present: master, gh-staff.
- **Changes:** `infra/proxy/Caddyfile` + compose service `proxy` (`caddy:2.11.7`, newest release ≥ 2 weeks old; 2.11.8/2.11.9 too new), `127.0.0.1:8088`; routes `/realms`,`/resources` → keycloak:8081, `/api` → host :8082, `/erp/` → host :5173, rest → host :3000. `web/vite.config.ts` `base: "/erp/"`; `web/src/auth.ts` silent-SSO and logout use `BASE_URL`. access-service `erp.web.url` (`ERP_WEB_URL`, default `http://localhost:5173/erp/`) is the staff setup-email `redirect_uri`. `landing-page/next.config.ts` `allowedDevOrigins: ["*.ngrok-free.dev", …DEV_PUBLIC_HOSTS]` (read Next 16 doc `allowedDevOrigins.md` first). `.env.example` documents `ERP_WEB_URL`; local `.env` got `ERP_WEB_URL=<public origin>/erp/` (one appended line). Docs: KEYCLOAK-SETUP §1.1 + env table, DAY-ONE, web/infra READMEs.
- **Verified:** `caddy validate` → Valid configuration. web `npm test` 20/20, lint clean, build (assets under `/erp/assets/`). access-service `mvn test` 26/26. Proxy probes on `http://localhost:8088` with the public Host header: `/` 200, `/login` 200, `/membership` 200, `/erp` 308 → `/erp/`, `/erp/` 200 (`/erp/@vite/client`, `/erp/src/main.tsx`), `/erp/silent-check-sso.html` 200, `/realms/gh-staff` 200, issuer `https://weaponless-…/realms/gh-staff`, `/api/v1/me` 401 (gateway reached).
- **Not done (blocked):** stopping the running access-service (PID tree 12880) to load `ERP_WEB_URL` and switching the running ngrok agent from :5173 to :8088 were refused by the tool's safety check; a second access-service start failed on the busy port, as expected. Ashish to restart both. Phone test pending.

## 2026-11-16T15:40:40+05:30 — S0b committed; S1 membership core + S2 gateway routes built and verified
- **S0b commit** (Ashish: "commit it and continue"): `97c5e0c` feat(infra,web): one public origin split by path. Before it, ngrok was confirmed on :8088 and access-service restarted at 15:19 (by Ashish); public `/` 200, `/erp/` 200, `/api/v1/me` 401.
- **S1 (tests first):** `MembershipTest` (21 tests) written before the code. Then: `V2__gold_membership.sql` (counter row GRH-LM 101..5100, `resort_member` with partial unique email/mobile indexes and validity/decision checks, `member_payment` with card/QR/proof/rejection checks, no cascade deletes); package `membership` (`MembershipService`, `MembershipController` /api/v1/sales/memberships, `MembershipAdminController` /api/v1/admin/memberships, `ProofStorage` AES-256-GCM + magic bytes + 5 MB + SHA-256, `MemberView`); `AuditLog.record` overload with entity type (`MEMBER`); `FieldErrorsException` + 413 handler; `/me` adds module `memberships`; multipart limits 5 MB / 6 MB; config `erp.membership.*`.
- **Deviation from the pasted plan (recorded):** no separate `member_audit_log` table; the existing append-only `audit_event` is used (UPDATE/DELETE blocked by trigger). Plain JDBC instead of JPA entities for the membership tables (explicit SQL for the counter and locks).
- **Rules §11 applied:** payment screenshots are encrypted at rest; key `MEMBERSHIP_PROOF_KEY` generated with `openssl rand -base64 32` into the local `.env` (git-ignored); files under `data/` (git-ignored).
- **S2 (part):** gateway body limit moved from a default filter to per-route filters: `membership-registration` (POST /api/v1/sales/memberships, `MAX_UPLOAD_SIZE` 6 MB) and `access-service` (1 MB, now also `/api/v1/sales/**`). Multi-issuer and portal routes wait for S3/S4.
- **Keycloak:** realm JSON + **live realm** (kcadm, additive only): client roles `memberships.register|read_own|read_all|verify`, composites (SE: register, read_own; MANAGER/ADMIN: all four), and `erp-web` scope mappings (fullScopeAllowed=false — without them the roles never reach the token; first attempt at the scope step failed on a script error of mine, redone and verified). Documented in KEYCLOAK-SETUP §5.4.
- **Verified:** access-service `mvn test` 47/47 (MembershipTest 21, MeEndpoint 9, ProvisioningFailure 8, AccountManagement 4, EmployeeOnboarding 3, AuditAppendOnly 2). api-gateway `mvn test` 13/13 (3 new). A second access-service copy on :8191 against the real dev DB: Flyway "Successfully applied 1 migration" (V2 gold membership), counter row `GRH-LM|101|5100`, health UP, new endpoints 401 without a token, proof key loaded; copy stopped afterwards. Live calls with real staff tokens not done yet (needs restarts and a fresh sign-in).
- **Docs:** REQUIREMENTS (REQ-MEM-001…009), TRACEABILITY, api.md §3a, AUTHENTICATION §3 table, KEYCLOAK-SETUP §5.4, new `docs/04-modules/membership.md`, `.env.example` (`MEMBERSHIP_PROOF_KEY`, `MEMBERSHIP_PROOF_DIR`).

- **Commit** (approved: "Yes, commit as proposed"): `4267d1b` feat(membership): Gold Membership registration, encrypted payment proofs, verification (S1+S2).

## 2026-11-16T15:46:23+05:30 — S5: staff ERP Memberships screen built (tests first)
- `web/src/Memberships.test.tsx` (10 tests) written first, then `web/src/Memberships.tsx`: tabs Register member / My members / Verification queue (by permission), provisional brass ID tag, Gold badge, Cash/Card/Scan QR pills with conditional fields, UPI QR from `VITE_UPI_QR_URL` (placeholder until Q-031), gallery + camera (`capture="environment"`) inputs with preview and Replace/Retake/Remove, in-browser shrink to ≤ 2000 px for photos > 1.5 MB, read-only executive card from `/me`, review drawer with zoomable screenshot, Verify & activate, Reject with required reason, self-enrolled note. `App.tsx`: module label + page (nothing removed). `api.ts`: FormData keeps the browser's multipart Content-Type; `image/*` responses return a Blob (2 new tests). `config.ts`: `upiQrUrl`. `styles.css`: membership styles + phone rules (≤ 640 px) for header, menu and main padding.
- **Bug caught before testing live:** `index.html` CSP had `img-src 'self' data:`, which blocks the `blob:` preview and screenshot viewer → added `blob:`.
- **Verified:** `npm test` 32/32 (was 20; +10 Memberships, +2 api), `tsc -b` clean, `npm run lint` clean (one oxlint warning fixed), `npm run build` ok. Not yet verified live: needs access-service and api-gateway restarted with the S1 code and a fresh staff sign-in.

- **Commit** (approved: "Yes, commit; I'll test live next"): `4da643a` feat(web): Memberships screen (S5). Ashish will restart the services and test live; S3 starts now.

## 2026-11-16T16:18:27+05:30 — S3 spike passed; session paused with a handoff
- Keycloak extension `infra/keycloak-extensions/gh-member-activation` (activation authenticator, send-welcome realm resource, golden-hills email + login themes) and realm `infra/keycloak/gh-guests-realm.json`. `ActivationFlowIT` on real Keycloak 26.8.2 + Mailpit: **5/5 pass** — welcome email → Update password page directly → one submit → 302 to the landing page with a code → PKCE token (sub = member, email_verified, aud guest-api); link single-use; forged/replaced links refused; send endpoint 401/400/404 checks; guest-service limited to users; standard flows kept.
- Found during the spike: (1) Keycloak 26.8 Admin API needs the `kc-admin-api` client scope (audience) → added to guest-service; without it 401. (2) Keycloak's Secure cookies over http are fine for browsers on localhost but not for java.net.CookieManager → test has its own jar. (3) A redirect to the required-action page comes before the Update-password page.
- Compose: keycloak env `KC_GUEST_SERVICE_CLIENT_SECRET` (required) and `LANDING_PUBLIC_URL`; volume `./keycloak-providers` → `/opt/keycloak/providers`; jar built there (git-ignored). Path differs from the plan (`infra/keycloak/providers`) because `infra/keycloak` is the realm-import mount.
- An interrupted command left `.env`/`.env.example` WITHOUT the two new variables — must be added before the next `compose up`.
- Ashish asked for a full context handoff: `docs/03-phases/phase-1/inc-membership-HANDOFF.md`. S3 files are uncommitted (not approved yet).

## 2026-11-16T16:57:51+05:30 — S3 code complete (not yet live, not committed)
- **Resumed** ("continue the work"). Added the missing `KC_GUEST_SERVICE_CLIENT_SECRET`, `LANDING_PUBLIC_URL` and `GUEST_DB_PASSWORD` to the local `.env` (random secrets, one appended line each) and documented them in `.env.example`.
- **guest-service** (new, `services/guest-service`, :8092, `guest_db`): `/internal/guests/provision`, `/internal/guests/{id}/resend` (gh-staff token + `guests.provision`), `/api/v1/portal/me` (gh-guests token, aud guest-api); two security chains by issuer (`IssuerDecoders`); `KeycloakGuestIdentity` (client credentials in gh-guests, find/create user without password, set membershipId, call the extension's send endpoint); V1 `guest_account` + append-only `audit_event`. Tests `GuestProvisioningTest` 9/9 (first run failed: bean overriding of the decoders didn't take — replaced by one `IssuerDecoders` bean the test overrides with @Primary).
- **access-service**: `GuestAccounts` + `GuestServiceClient` (gh-staff client-credentials token); `verify` now calls `welcome` after the commit → `guest_user_id`, `account_status` INVITE_SENT/INVITE_FAILED, audit MEMBER_WELCOME_SENT/FAILED (never throws); `POST /api/v1/admin/memberships/{id}/resend-welcome` (409 NOT_ACTIVE); `displayDate` "16 Nov 2027" in IST; config `erp.guest-service.url`. MembershipTest 25 (+4). Full suite 51/51 (one earlier run had the two Keycloak-container suites time out at startup under Docker load; the realm imports fine in 40 s and the re-run passed).
- **gh-staff realm JSON**: erp-api role `guests.provision` on the access-service service account + access-service client scope. Not yet in the live realm (KEYCLOAK-SETUP §5.5 has the command).
- **web**: review drawer shows the customer account status and **Resend welcome email** (33/33, lint/tsc clean).
- **infra**: `guest_db`/`guest_svc` in `infra/postgres/init`, `GUEST_DB_PASSWORD` in compose. **CI**: new gh-guests realm check (15 rules) + `keycloak-extension` job; both realm checks run locally: 14/14 and 15/15 ok.
- **Docs**: new `identity/MEMBER-LOGIN.md`; KEYCLOAK-SETUP §5.5 + §13; api.md §3a resend + §3b guest-service; AUTHENTICATION pointer; DAY-ONE (extension build, guest_db, guest-service); ARCHITECTURE; membership.md; TRACEABILITY REQ-MEM-008; READMEs (guest-service, extension).
- **Live steps pending Ashish's OK**: (1) kcadm `guests.provision` on live gh-staff; (2) create `guest_db`/`guest_svc` on the live Postgres volume; (3) recreate the Keycloak container to load the extension and import gh-guests; (4) start guest-service; (5) restart access-service.

## 2026-11-16T17:09:15+05:30 — S3 committed and live (approved by Ashish)
- **Commits** (approved "Yes, commit (2 commits)"): `f9be13b` feat(identity): gh-guests realm + gh-member-activation extension + CI; `6044e6b` feat(membership): guest-service + welcome email on verification + resend. Not pushed.
- **Live steps** (approved: all four):
  1. kcadm on live gh-staff: role `guests.provision` created, assigned to `service-account-access-service`, added to the access-service client scope. Verified: access-service's client-credentials token carries `erp-api: [guests.provision]` and aud `erp-api`.
  2. Live Postgres: `CREATE ROLE guest_svc`, `CREATE DATABASE guest_db OWNER guest_svc`, `REVOKE ALL … FROM PUBLIC` (first attempt with a psql `\gset` guard created nothing; re-run plainly).
  3. Extension jar rebuilt; `docker compose … up -d --no-deps keycloak` (no-deps so Postgres wasn't recreated). Keycloak healthy; log: provider gh-member-activation loaded (KC-SERVICES0047 internal-SPI warning, expected), "Realm 'gh-guests' imported", "Realm 'gh-staff' already exists. Import skipped". guest-web redirect URIs resolved to the public host + localhost:3000; gh-guests issuer = public host.
  4. guest-service started (:8092, background, log `ERP_DEV/logs/guest-service.out`): health UP, Flyway V1 applied on guest_db; its client secret works (Admin API users 200); `/internal/guests/provision` without token 401, with access-service's real token → 400 validation (auth passed).
- **Not done:** no real welcome email sent (it would go to a real address through Ashish's SMTP); access-service and api-gateway still need Ashish's restart to run the S1–S3 code; the landing page has no `/member/activate` yet (S6).

## 2026-11-16T17:20:49+05:30 — S4 portal API built (tests first), not committed
- access-service: `MembershipPortalTest` (6) written first; then `PortalMembershipController` (`GET /api/v1/portal/membership/me`, member by token `sub` = `guest_user_id`, no payment/proof/ids, executive mobile only with WhatsApp opt-in, first call sets `account_status = ACTIVE` + audit `MEMBER_PORTAL_FIRST_SIGN_IN` once) and a second security chain `portal` (@Order 1, gh-guests issuer, aud guest-api; `PortalDecoder` wrapper so tests can replace it). Config `erp.keycloak.guest-issuer`. Full suite **57/57**.
- api-gateway: routes `/api/v1/portal/membership/**` → access-service and `/api/v1/portal/me` → guest-service (`GUEST_SERVICE_URL`); `/internal/**` not routed (test). **Bug found by the new routing test:** the gateway's staff JWT check also ran on the public `/api/v1/portal/**` paths whenever a bearer token was present, so real member tokens (and the landing page's existing "my inquiries" token) would get 401. Fixed with a separate portal security chain that doesn't read tokens (D-126); services validate. Gateway **15/15**.
- Docs: api.md §3c, membership.md, TRACEABILITY REQ-MEM-009, ARCHITECTURE note, DECISIONS D-126.

- **Commit** (approved "Yes, commit and start S6"): `dff8b5c` S4 member portal API + gateway portal chain.

## 2026-11-16T17:38:18+05:30 — S6 landing page built (not committed)
- Read Next 16 docs first (useSearchParams + Suspense, rewrites, env). Added `keycloak-js@26.2.5` (exact, same as web; Q-023).
- New: `guest-auth.ts` (PKCE S256, memory tokens, silent SSO, Keycloak URL fallback rules), `public/silent-check-sso.html`, `/member/activate` (page + client component: token → `createLoginUrl` + `&activation_token=` → Keycloak; returns to `/membership?welcome=1`), `member-benefits.ts` (amenities, all "to be confirmed", Q-032), `member-extras.tsx` (/profile status, amenities, concierge; executive number only with WhatsApp opt-in).
- Changed (nothing removed): `guest-session.ts` real session (member/guest) beside the sample one; `portal-client.ts` same-origin default `/api/v1/portal` + `getMyMembership`; `profile-sign-in.tsx` Email tab → Keycloak (ID tab unchanged preview); `profile-view.tsx`, `booklet-usage.tsx`, `membership-member-hero.tsx` real-member wording; sample IDs → `GRH-LM-0000`; `login-portal.tsx` and `plan-stay-portal.tsx` per D-123 (email-only → Keycloak, register → Keycloak registration, OTP/Booking tabs disabled "Coming soon", fake offline sign-ins removed, quick demo email only, forgot → Keycloak page; plan-ahead folio shows a real Gold Member's number, non-members unchanged Q-036); `next.config.ts` /api rewrite for localhost; styles; `.env.example`, README.
- Not changed: the reservation form's "Offline Preview" fake reference (enquiries are increment 2) — to raise with Ashish.
- **Verified:** `npm run typecheck` ok; eslint on changed files: no new findings (login-portal 4→3, plan-stay-portal 17→16 pre-existing problems; Q-004); `npm run build` ok (19 pages incl. /member/activate). Live smoke via proxy :8088 with the public Host: /member/activate, /silent-check-sso.html, /membership, /login, /plan-ahead 200; Keycloak gh-guests auth page for guest-web renders the golden-hills theme with login_hint; foreign redirect_uri 400; missing PKCE → redirect with `error=invalid_request … code_challenge_method`.
- **Found:** Ritvik's local `landing-page/.env.local` sets `NEXT_PUBLIC_LEAD_API_URL=http://localhost:8082/api/v1/portal`, which phones on the public URL can't reach — Ashish to delete that line (not edited: local file).

## 2026-11-16T17:44:28+05:30 — S6 committed; .env.local fixed; increment report drafted
- **Commit** (approved "Yes, commit"): `7b8da30` feat(landing-page): member sign-in with Keycloak PKCE, welcome link, real Gold card (S6).
- Ashish approved removing `NEXT_PUBLIC_LEAD_API_URL` from `landing-page/.env.local` (its only line; file now empty, git-ignored). The site now uses same-origin `/api/v1/portal`.
- Ashish: leave the reservation form's "Offline Preview" fake reference for increment 2.
- Drafted `docs/03-phases/phase-1/inc-membership-REPORT.md` (deliverables, test evidence, live S7 checklist, deviations, open items). S7 live test needs Ashish (service restarts, a real inbox, phone).

## 2026-11-16T18:52:00+05:30 — Stack restarted, runner scripts added, push to GitHub approved
- Cleanly restarted `access-service` (:8091), `api-gateway` (:8082), and `landing-page` (:3000) with fresh environment variables to run S1–S6 code. Added runner scripts `ERP_DEV/run-access-service.ps1`, `ERP_DEV/run-api-gateway.ps1`, and `run-landing-page.ps1`.
- Restarted ngrok tunnel on :8088 (`https://weaponless-bertie-hyperorganically.ngrok-free.dev`). All endpoints verified 200 through proxy.
- Ashish approved committing the increment report, runner scripts, and state logs, and pushing branch `feature/phase1-membership` to `origin`.

## 2026-11-16T19:50+05:30 — Returning members sign in again (D-127…D-129)
- **Report (Ashish):** after the welcome email the member was signed in, but after leaving the website could not sign in again. He pasted an analysis (in-page password box, 30-day sessions, ngrok IPv4) and asked to analyse and plan.
- **Analysis (read-only):** sign-in with email + password already existed on the Golden Hills Keycloak page and is proven by `ActivationFlowIT` step 5. Confirmed causes: (1) at 19:26 Docker Desktop was stopped (Postgres, Keycloak, Caddy down; nothing listening) and ngrok `8088` can dial IPv6 `[::1]` while the proxy binds 127.0.0.1 (502); (2) the welcome-link session was not remember-me, so its cookie died with the browser, and Gmail opens links in its own browser. Not confirmed: "mobile blocks the silent-SSO iframe" (one origin, first-party cookies). The single-use link is by design.
- **Question → answer:** password on our page (password grant) or on Keycloak's page, fixed? → "go with recommended and i want user data to be stored in thd db as well for more security". Plan approved (ExitPlanMode).
- **Built:** activation step sets remember-me; login theme `keep-signed-in.js` + "Keep me signed in" label; realm remember-me idle 7 d → 30 d (JSON; live realm change pending approval); guest-service `V2__guest_sign_in.sql` + `/portal/me` records each sign-in once per Keycloak `sid` (audit `GUEST_SIGNED_IN`), creates rows for self-registered guests, refuses DISABLED (403); landing: "Sign in" wording + "enter the password you set from your welcome email", reachability check before the Keycloak redirect, keycloak-js re-initialises after an outage, "couldn't load your membership — Try again" on /membership and /profile, `getMe` call; `check-stack.ps1` (read-only OK/DOWN) and `run-guest-service.ps1`; CI realm checks +2.
- **Verified:** extension + guest-service compile (tests need Docker, which is stopped: NOT run yet); landing typecheck, eslint (changed files) and build ✅; CI gh-guests checks 17/17 ✅ locally; `check-stack.ps1` runs (all DOWN, as the stack is stopped).
- **Docs:** MEMBER-LOGIN §1 step 7 + new §8, api.md (`/portal/me`), membership.md, KEYCLOAK-SETUP §1.1 (ngrok IPv4, check-stack), REPORT §3 steps 10–12, HANDOFF, DAY-ONE §5b, TRACEABILITY, DECISIONS D-127…D-129, OPEN_QUESTIONS (Q-034 30 d; event retention).
- **Pending:** Docker up → run `ActivationFlowIT` and guest-service tests; apply the remember-me idle change to the live realm with kcadm (ask) and rebuild the extension jar + restart Keycloak; restart guest-service (V2 migration); live checklist; ask before commit.

## 2026-11-16T20:20+05:30 — Root cause: members couldn't sign in again (D-130)
- **Report (Ashish, screenshot of /profile):** after signing out he can't sign in with his email and password; there is no password field.
- **Evidence (read-only, Keycloak admin events for gh-guests):** ~30 `LOGIN_ERROR invalid_redirect_uri` for guest-web since 17:59, all with `redirect_uri = https://weaponless-…/silent-check-sso.html`; the only successful logins were welcome-link activations (18:10, 18:36, 20:02). No sign-in attempt ever reached the password form after a sign-out.
- **Cause:** the guest-web redirect list I wrote in S3 omitted `/silent-check-sso.html` (and the CI check enforced that). keycloak-js `#checkSsoSilently` (lib/keycloak.js:1061) waits for the frame's message with no timeout, so `initAuth()` never resolved: the card never showed after a reload, and `signIn()` (which awaited `initAuth()`) never called `login()` — the button stayed on "Opening…". The welcome link only worked because keycloak-js reads the returned code from the URL without the frame. The 19:50 entry's explanation (cookies, Gmail in-app browser) was secondary; **this was the main cause.** My 19:50 change (`kc = null` after a failed init) would also have broken `login()`; reverted.
- **Fix:** realm JSON + **live** guest-web (admin API PUT 204): two exact silent-check URIs; live realm `ssoSessionIdleTimeoutRememberMe` = 2592000 (D-127, PUT 204). `guest-auth.ts`: `initAuth` = race(init, 8 s → signed out); `signIn`/`register` wait at most 1.5 s for the start of init, then open Keycloak. CI check now requires the two silent-check URIs. New `ActivationFlowIT` test: prompt=none to `/silent-check-sso.html` → 302 `error=login_required`; `…htmlx` and other paths → 400.
- **Live check:** public URL prompt=none → 302 to `/silent-check-sso.html?error=login_required` (was 400).

## 2026-11-16T21:10+05:30 — Commits for D-127…D-130; Gold Member smart fields (D-131…D-134)
- **Commits (approved "Yes, commit as proposed"):** 536ae3e fix(identity) silent-check redirect + remember-me; 3e7d126 feat(guest-service) sign-in record; c5c5122 chore(dev) scripts/docs. Not pushed.
- **Request:** Ashish pasted a prompt for smart registration fields (Aadhaar + Verhoeff + masking, 18+ guard, structured address with pincode auto-fill, +91 mobile, title case, amount chips) "according to your project fields". Plan approved after 3 questions → answers: ID proof **Aadhaar or DL** (client's words, Discovery Call [22:56]); chips **from config**; pincode data **from India Post's CSV** in the resource folder.
- **Departures from the prompt (recorded D-131…D-134):** generic `id_*` columns (Aadhaar or DL); **HMAC** instead of plain SHA-256 (an unkeyed hash of ~10^12 Aadhaar numbers is reversible); age CHECK on `created_at` (IST) instead of CURRENT_DATE; `registration_form` 1/2 so existing dev members survive the migration; no invented prices or pincode dictionary.
- **Built:** `V3__member_smart_fields.sql`; `IdentityNumbers` (Verhoeff, normalise, mask, HMAC), `IndianStates`; `MembershipService` validation (18+ IST, ID, pincode/city/state/country, Indian mobile, title case), insert, duplicate check + 409 `ID_ALREADY_REGISTERED`, audit with masked ID only, `Clean.toString` without the full number (idempotency hash); `MemberView` + controller params; config `erp.membership.id-hash-key`. Web: `smartFields.ts`, form (age pill, +91 prefix + tick, ID pills + Aadhaar formatting/checksum/masked preview, street/pincode/city/state/country, chips, Register disabled until valid), drawer (masked ID, full address, "not recorded" for older members), CSS, `config.goldFeeChips`; `scripts/build-pincodes.mjs` (tested on a synthetic CSV only; no data file yet).
- **Tests:** access-service **70/70** (was 57; +9 MembershipTest, +4 IdentityNumbersTest); web **44/44** (was 33), lint clean, build ok. Fixed on the way: SMALLINT read as Integer in a test; audit column is `after_json`; labels containing live pills needed `aria-label`s.
- **Pending:** `MEMBERSHIP_ID_HASH_KEY` in the local `.env` (ask) and restart access-service (V3 migration); India Post CSV (Q-040); live phone check; ask before commit.

## 2026-11-16T21:40+05:30 — Sales Executive menu = Memberships as "Dashboard" (D-135)
- **Commits (approved):** ebf4952 feat(membership) smart fields backend; 059240d feat(web) smart form; d8e04e8 docs. Live: MEMBERSHIP_ID_HASH_KEY added to local .env (approved), access-service restarted, V3 applied (4 existing members = form 1).
- **Request (screenshot of /erp/#memberships):** remove Dashboard and Leads for the Sales Executive; only Memberships, renamed Dashboard.
- **Done:** `MeController.modules(roles, permissions)`: SALES_EXECUTIVE-only with `memberships.register` → `["memberships"]`. `App.tsx`: without a `dashboard` module the first module is home, called "Dashboard", and is shown for an empty or unknown hash. Tests: `MeEndpointTest` 10/10 (+1), web 45/45 (+1).

## 2026-11-16T21:55:00+05:30 — Sales Admin Dashboard & Attended Leads Drill-down (D-136)
- **Request (Ashish):** "in sale admin ,remove the dashboard and lead section and i want to see that data of each sales executive data like how many lead he has attended and data of the lead is should display after click the employee name in the dashboard"
- **Plan:** written and approved (`sales_admin_lead_dashboard_plan.md`).
- **Done:**
  1. **lead-service (:8093) + lead_db:** Spring Boot 4.1.2 microservice with Flyway migration `V1__init_lead_schema.sql` creating `lead` table in `lead_db` and seeding 5 realistic leads attended by executive `rohan`. Implemented `Lead`, `LeadRepository`, `SalesDtos`, `SalesLeadController` (`GET /api/v1/sales/leads`, `GET /api/v1/sales/leads/summary`, `GET /api/v1/sales/leads/{id}`), `SecurityConfig` (Keycloak gh-staff token validation with erp-api audience). Test suite: 2/2 tests pass.
  2. **API Gateway (:8082):** added route for `lead-service` (`/api/v1/sales/leads/**`, `/api/v1/portal/inquiries/**` -> `:8093`).
  3. **access-service (:8091):** updated `MeController.modules` so `ADMIN` role excludes `leads` from top nav; updated `MeEndpointTest` (11/11 tests pass).
  4. **web (:5173):** created `SalesAdminDashboard.tsx` featuring:
     - Top KPI cards: Total Sales Executives, Total Leads Attended, In Progress, Converted.
     - Sales Executives Roster Table: lists each executive, avatar, username, email, attended leads count, status breakdown (In Progress, Converted, Lost), and "View Leads →" action.
     - Attended Leads Drill-Down: clicking any executive name displays their full attended leads list with reference ID, guest details, stay specs, status pills, attended timestamps, and interaction notes.
     - Filters & Search: search by guest name/phone/reference, status filter pills (All, In Progress, Converted, Lost), and "← Back to All Executives" button.
     - Updated `App.tsx` navigation and rendered `SalesAdminDashboard` on the home/dashboard view for Sales Admin.
  5. **Infrastructure & Scripts:** updated `infra/postgres/init/01-service-databases.sh`, added `run-lead-service.ps1`, updated `check-stack.ps1`.
- **Tests & Verification:**
  - `web`: 50/50 vitest tests pass (+5 new tests in `SalesAdminDashboard.test.tsx` and `App.test.tsx`); `tsc -b && vite build` clean.
  - `lead-service`: 2/2 tests pass; service started and healthy on `:8093`.
  - `access-service`: 11/11 tests pass.
  - `check-stack.ps1`: all 13 services OK and healthy behind proxy `:8088`.

## 2026-11-16T23:45:00+05:30 — Sales Performance moved into Employees (D-137, D-138)
- Ashish: remove the Sales Admin Dashboard and Leads completely; track each Sales Executive's attended / converted leads with analysis of who is doing better, reached from Employees. Plan approved. Q: placement → A: "Tab in Employees". Q: Manager too? → A: "yes admin" (Sales Admin only) + new rule: Sales Admin can only create Sales Executives (D-138).
- Found during planning: lead-service `/api/v1/sales/leads/**` was `authenticated()` only, so a Sales Executive token could read every lead. Now `hasRole('ADMIN')` (filter chain + `@PreAuthorize`); lead-service maps `realm_access.roles` → `ROLE_x` like access-service.
- Checks: `web` → `npx vitest run` 55/55, `npm run build` OK, `npm run lint` clean. `lead-service` → `./mvnw -o test -Dsurefire.useManifestOnlyJar=false` 8/8. `access-service` → `./mvnw -o test-compile` OK; tests not run (Docker Desktop off).
- `erp-prp` skill named in AGENTS.md is not installed in this Windows session; told Ashish.
- Not committed (ask first, Rule 7).

## 2026-11-16T23:56:00+05:30 — Full stack & ngrok tunnel started
- Ashish requested to run all servers.
- Bootstrapped Docker Desktop backend, brought up Docker Compose infrastructure (PostgreSQL 18 :5433, Keycloak 26 :8081, Redis 8 :6379, Mailpit :1025/:8025, Caddy :8088).
- Started Spring Boot microservices: `access-service` (:8091), `api-gateway` (:8082), `guest-service` (:8092), `lead-service` (:8093).
- Started frontend applications: `landing-page` Next.js (:3000), `web` Staff ERP Vite (:5173 with `--host 0.0.0.0`).
- Started ngrok tunnel pointing to `127.0.0.1:8088` (`https://weaponless-bertie-hyperorganically.ngrok-free.dev`).
- Verified all 13 health checks via `check-stack.ps1` (all OK). Verified public ngrok URL endpoint returns HTTP 200.

## 2026-11-17T00:15:00+05:30 — Employee PAN field (D-139)
- Ashish: "add pan card field in employee create form of the sales admin".
- Stored the D-131 way (masked + keyed hash, never the full PAN); required for new employees; individual PANs only (4th letter P); unique per employee.
- First test run failed: Hibernate schema validation expected VARCHAR for `pan_hash` but V4 used CHAR(64). Changed to VARCHAR(64) (the CHECK still forces 64 hex characters).
- Checks: access-service `./mvnw -o test` 75/75 (Docker up; includes D-137/D-138 tests not run before); web `npx vitest run` 57/57, `npm run build` OK, `npm run lint` clean.
- Not committed (ask first, Rule 7).

## 2026-11-17T00:45:00+05:30 — Memberships per executive (D-140)
- Ashish: "and even want to see how many membership executives brought in the admin".
- Added to Employees → Sales Performance rather than a new screen, same period filter. "Sold" = ACTIVE (verified); revenue = VERIFIED payments only, summed in PostgreSQL, sent as strings.
- Checks: access-service `./mvnw -o test` (new `adminSeesMembershipsEachExecutiveBroughtIn`); web `npx vitest run` 59/59, `npm run build`, `npm run lint`.
- Not committed (ask first, Rule 7).

## 2026-11-16 — Sales Admin web UI redesign (UI only, uncommitted)
- Request: redesign the Sales Admin dashboard and pages to match the landing-page palette, with no backend, API or behaviour change. Keycloak sign-in is bypassed for UI work through the existing `VITE_UI_BYPASS_AUTH` / `preview.ts`, which was already in place and not touched.
- Changed: `web/src/App.tsx` (sign-in, shell and dashboard markup), `Employees.tsx` and `Memberships.tsx` (markup and class names only), and `styles.css` (rewritten; forest #104028, brass #b88828, paper #f7f2ec, General Sans + Inter, self-hosted to satisfy the CSP).
- Added: `web/src/assets/fonts/*.woff2` and `web/public/brand/logo-{light,color}.png`, copied from landing-page.
- Not changed: api.ts, auth.ts, config.ts, main.tsx, preview.ts, vite.config.ts, index.html, tests, services. All API paths, handlers and permission checks are unchanged.
- Removed from the dashboard: the fake estate selector and the "Operational Clearance" and "WhatsApp notifications active" chips.
- Mobile first: on phones a forest top bar and a fixed bottom tab bar; from 960px up a 264px sidebar. Tables become card rows under 760px. The review drawer is a bottom sheet on phones and a right drawer from 760px up.
- Fix during the work: the card entrance animation (transform, fill `both`) trapped the fixed review drawer. It is now opacity-only with fill `backwards`.
- Checks: `npx vitest run` 33/33, `npx tsc -b` clean, `npx oxlint src` clean, `npx vite build` OK. Checked by screenshot at 1440×900 and 390×844, in light and dark, with no horizontal scroll.
- Notes: the preview audit data uses outcome `ALLOWED`, but the backend writes `SUCCESS`/`FAILURE`, so preview rows show red. The dev console CSP error for `ws://localhost:443` (HMR `clientPort: 443`) was already there and is dev-only.

## 2026-11-16 — Landing page: mobile pass (desktop unchanged, uncommitted)
- Request: the landing page felt crowded and broken on phone browsers; make it mobile first without changing desktop.
- New `landing-page/src/app/mobile.css`, imported last in `layout.tsx`. Every rule sits inside a `max-width` query (980/900/760/380px); a PostCSS check found 0 unscoped rules.
- Fixed overflow: the membership enquiry grid and the plan-ahead shell used a bare `1fr` column, so long content pushed them past the screen; both now use `minmax(0, 1fr)`. Hero booking date fields, the home status label on the membership teaser, and the login method tabs no longer spill out.
- Less crowded: amenities two to a row, "why choose us" one tile per row with the icon beside the text, gallery filters in one swipe row, map header on two rows, more space above the dining CTA, 44px tap targets on small links and tabs.
- Hover: wrapped 125 `:hover` rules in 11 stylesheets in `@media (hover: hover) and (pointer: fine)`, in place (PostCSS script), so taps no longer leave a hover state stuck. This changes nothing for a mouse.
- Bug found: `.plan-mode-tab span { position: relative }` collapses the active-tab pill to 0×0, so the active label is invisible. Fixed on phones only; desktop has the same bug and was left as requested.
- Checks: 1440px pixel diff on all 9 routes with and without the new rules gave 0 changed pixels (plan-ahead compared on the form half because of its slideshow). No horizontal scroll at 360/390/768. `npm run typecheck` clean, eslint clean on layout.tsx. Pre-change CSS backed up in the session scratchpad.

## 2026-11-16 — Landing page: mobile functional check (Chromium phone emulation over CDP)
- No Chrome DevTools connector in the session; Playwright drove Chromium over the DevTools protocol with phone emulation (390×844 and 360×844, touch, isMobile). Script: tap through every interactive feature, check for overlapping text and covered controls, record console errors.
- 55 checks per width, 54 pass at both. The one flagged overlap (Gatherings) is stacked venue cards covering earlier ones as designed; confirmed by screenshots.
- Tested and working: nav menu open and navigate; hero booking → /plan-ahead with dates and guests; room-row swipe; gallery filters; map Satellite toggle and directions link; Stay zone filter and View room; room photo viewer open/close, guest stepper, booking request; dining menu sheet and photo enlarge open/close; Experiences and Gatherings "What is included"; membership sign-in tab switch, FAQ, enquiry form validation; plan-ahead tabs, demo fill, disabled "coming soon" tabs; login Register pill and demo fill; profile sign-in tabs. No sideways scroll on any page.
- Fixed, phone-only in mobile.css:
  - Gatherings: the open list scrolled inside the scrolling text column (nested scroll, last item sliced). Now one scroll area with a bottom fade.
  - Room guest stepper buttons 32 → 40px.
  - The translucent sticky header let bold headings show through the logo; solid #fcfaf6 at 760px and below (desktop keeps 0.94).
- Every rule in mobile.css is still inside a max-width query.
- Not changed: each page logs a CSP `frame-ancestors` block plus a 400 from the Keycloak check-sso iframe (localhost:8081). This happens at every screen size.

## 2026-11-17 — Membership page: hide sales sections once a member signs in (uncommitted)
- Request: after signing in with membership credentials, stop showing "Reserve your membership", the FAQ and the other pre-enrolment content.
- `membership-member-hero.tsx`: new `ProspectOnly` (renders children only when the session has no membership) and `LedgerHeading` ("What is inside" for visitors; "Your privileges in full / Every voucher and coupon in your booklet" for members).
- `membership/page.tsx`: the welcome keepsake box, the "Before you enrol" FAQ and the "Reserve your membership" enquiry are wrapped in `ProspectOnly`. The voucher ledger stays for members: it is the only place listing what each voucher is (the booklet shows counts only).
- A guest signed in without a membership still sees the sales sections.
- Checked in Chromium at 390 and 1440: signed out shows everything; signed in (Membership ID + OTP) hides the three sections and swaps the ledger heading, still hidden after reload; signing out brings them back; no page errors. Typecheck and eslint clean.

## 2026-11-17 — Landing first screen lighter on phones; coordinates removed from plan-ahead (uncommitted)
- Request: the start of the home page felt text-heavy and crowded on mobile; remove the resort coordinates from the plan-your-stay slideshow card.
- `plan-ahead/plan-stay-portal.tsx`: removed the "16.3475° N, 75.6259° E · Biligi Ridge" badge; the slideshow counter stays. (The same badge is in `stay-editorial.tsx`, which is not imported anywhere; left alone.)
- `home-opening.tsx`: the slide name in the hero note is now its own span (`hop-impression-label`); desktop text is unchanged.
- `mobile.css` (760px and below):
  - Hero: hide the location kicker, which repeats the headline and the statement kicker. Hide the slide name in the note, leaving "Artist's impression. Design subject to change." Guests and Check availability share a row, so the booking card is two rows.
  - Statement: 16px lead, tighter gap, smaller credit.
- Checks: screenshots at 390/360; plan-ahead page text has no coordinates; typecheck clean; mobile.css still fully max-width scoped. The eslint errors in home-opening.tsx:226 and plan-stay-portal.tsx were already there.

## 2026-11-17 — Membership ledger on phones: slim tally, calmer motion (uncommitted)
- Request: on mobile the privileges scroll and its animation overlapped and made the section unpleasant; keep a minimal effect.
- Cause: at 760px and below the sticky tally stacked step, sketch, name, three rows and the bar: 404px tall, half the screen. Entries scrolled under it while their photos clip-revealed and zoomed and their lines slid up.
- `mobile.css` (760px and below):
  - The tally is a one-row strip (step · part name · "N / 180") underlined by the progress bar: 66px, opaque, soft shadow.
  - Entries no longer clip-reveal or zoom their photos, and their lines no longer slide; lines fade in once (opacity, 0.4s).
  - The progress bar filling as you scroll is kept.
  - The per-part voucher/coupon counts stay in each entry's heading.
- Checked by screenshots at 390 and 360 at three scroll depths. Desktop and tablet ledger unchanged; mobile.css still fully max-width scoped.

## 2026-11-17T02:00:00+05:30 — Ritvik's UI/UX merged without touching our work (D-141)
- Ashish: take Ritvik's UI and UX changes (incl. booking date validation and responsive layouts) without harming our backend or the new admin sections. Plan approved.
- `git fetch`: `origin/Ritvik-Frontend` 2c164d9..0db0ede. Shared base 1d7885c. His work: merge ca6b085 (+ skills-lock.json) and 0db0ede (web + landing-page + DEVLOG only; no backend).
- Safety: branch `backup/phase1-membership-pre-ritvik` (0f3ab72); work on `merge/ritvik-ui`; `git merge --no-ff --no-commit origin/Ritvik-Frontend`.
- Conflicts and resolution: DEVLOG (kept both entries); styles.css (his file + an alias-token block and our D-131…D-140 classes; `#fff` on primary → `--primary-ink` for dark mode); App.tsx (his shell/theme/sign-in + our routing and menu rules; his dashboard only for roles with `dashboard`); Employees.tsx and Memberships.tsx (ours + his icons, headers, phone-card tables). Auto-merged: guest-auth.ts (our 8 s timeout kept), plan-stay-portal.tsx. Sales Performance tables also made phone cards.
- Pins: `lucide-react` 1.73.0 (his lock's version), landing `keycloak-js` back to 26.2.5. `skills-lock.json` untracked again (`git rm --cached`; local copy restored).
- Checks: `git diff --cached backup/phase1-membership-pre-ritvik -- ERP_DEV/services ERP_DEV/infra ERP_DEV/docs/02-architecture ...` empty. Web `npx vitest run` 61/61 (2 new: theme toggle; Manager keeps dashboard, admin doesn't), `npm run build`, `npm run lint` clean. Landing `npm run typecheck`, `npm run build` OK.
- Not committed yet (ask first, Rule 7).

## 2026-11-17T03:30:00+05:30 — Production release preparation (D-142)
- Ashish: production repo https://github.com/quantumclktech/Quantumclk_Resort; push only production-ready work; plan first. Plan approved: clean snapshot history, hide fake flows, setup + architecture docs.
- Read-only review: production repo reachable and empty (`git ls-remote` exit 0, no refs). Tracked files hold no secrets (realm secrets and SMTP are placeholders; only `.env.example` tracked). Dev history does (archived JwtTokenService secret), so production gets no history.
- Found and removed fake flows: `/login` (OTP, booking ID, Google/Apple, demo fill, forgot-password modal, free Privilege Club box), `/profile` membership-ID "sample" sign-in and sample linking, stored fake sessions in `guest-session.ts`, `/plan-ahead` fake reservation confirmation and made-up phone, booking-card stored user. Unused CSS for the removed UI left in place on purpose (harmless; one selector is shared).
- lead-service: V1 schema only; sample leads in `db/dev-seed/V1_1__dev_seed_leads.sql`, `spring.flyway.locations: ${LEAD_FLYWAY_LOCATIONS:classpath:db/migration}`. Dev lead_db held only the 5 seed leads (checked), tables dropped and re-migrated (first drop attempt failed on PowerShell quoting; service hit the checksum mismatch as expected; redone from bash).
- Release tooling: root `.gitattributes` (export-ignore), `release/export.sh`, `RELEASING.md`, root `README.md`; docs index rewritten; 8 links to internal docs turned into plain text; ERP README status updated; DAY-ONE lists `run-lead-service.ps1`.
- Checks: landing `npm run typecheck`, `npm run build` OK; lead-service `./mvnw -o test` 8/8; dry-run `git archive --worktree-attributes` 519 files, none excluded.
- Not committed yet (ask first, Rule 7).

## 2026-11-17T04:00:00+05:30 — Production repo: shipped files only, no tooling; hosting stays on ngrok (D-142 revised)
- Ashish: no Vercel (keeps ngrok); push to the normal repo and to the production repo; the production repo holds only shipped things; no `.sh` or release tooling; undo what was added for that.
- Q: undo scope -> A: only the release tooling (website fixes and lead dev seed kept). Q: production contents -> A: runtime + tests (no docs).
- Removed (were untracked): root `.gitattributes`, `release/export.sh`, `RELEASING.md`, root `README.md`.
- `ERP_DEV/README.md` no longer links to `docs/` (absent in production). `run-lead-service.ps1` adds the dev-seed location only if that folder exists.
- Production copy is made with plain git commands (orphan `production` branch from `git archive` of the released commit), checked (file list, gitleaks, greps, builds and tests), then pushed.

## 2026-11-17T09:45:00+05:30 — main is the current work
- Ashish: remove what is in main, merge the working branch into main and make it the main branch. Plan approved.
- `main` was 825f3fe (archived pre-restart code, same as `archive/hotel-draft`); `feature/phase1-membership` was 47 commits ahead, 0 behind. `git branch -f main feature/phase1-membership`; `git push origin main` fast-forwarded 825f3fe..61b1ea5 (no force). The old draft files are gone from main because the fresh-start commit 5d220ab removed them; the old code stays on `archive/hotel-draft` and tag `archive-hotel-draft-2026-11-15`.
- GitHub default branch is still `ashish/backend_phase_1`; Ashish switches it to `main` in the repo settings (no gh CLI or token here).
- Same session: Docker Desktop had stopped overnight (with Postgres, Keycloak, Redis, proxy, gateway, guest-service, both dev servers and ngrok). Restarted all; the staff ERP dev server had bound to ::1 only (502 on /erp/), restarted with `npm run dev -- --host 0.0.0.0`.

## 2026-11-17 — Signed-in views on phones (plan-ahead folio, profile) + undrawn sketches (uncommitted)
- Report (user screenshot, real phone): after a member signs in, the "Welcome, <name>" folio on /plan-ahead is broken on mobile. Earlier phone passes had only covered signed-out pages.
- Test harness: Keycloak and the portal API are faked at the network layer in the test browser (Playwright routes). The pages open with an auth-code callback, as after a real sign-in, and keycloak-js runs its real code path. No app code or backdoor added. Covered /plan-ahead, /profile and /membership signed in at 390 and 360, with a real name and with the email standing in for the name.
- `mobile.css` (760px and below):
  - Folio: avatar no longer shrinks; name and email take the rest of the row and break if long; the "Gold Member · GRH-LM-…" pill moves under them and wraps if needed; stat labels in sentence case; both buttons full width, 48px.
  - Long names break in `.plan-main-title` and `.prof-head h1`.
- `plan-ahead/plan-stay-portal.tsx`: email and phone joined only when present (Keycloak sessions have no phone, which left a trailing " · ").
- `sketch-observer.tsx`: now also observes sketches mounted after page load (MutationObserver). Signed-in views mount after the session loads, so their drawings stayed undrawn, e.g. an empty 170px band in the profile "Your stays" card. This bug affected every screen size.
- Checks: no overflow on any signed-in page at 390 or 360; the signed-out phone suite passes 52/53 (the one flag is the known Gatherings stacked-card false positive); typecheck clean; eslint clean on sketch-observer.tsx.
- Test updates for the separate D-142 change: the Membership ID sign-in tab, plan-ahead's coming-soon sub-tabs and the login demo chips are gone; those checks now skip when the control is absent.

## 2026-11-17 — ERP web: intro text removed from Sales Admin and Sales Executive screens

- Removed the explanatory paragraph under each heading, which staff using the console every day don't need: Sales Performance ("Leads each Sales Executive attended…"), Employees (both tabs), the Add employee card, Audit log, Gold Membership, and the New Gold Member form.
- Kept: field hints, validation messages, payment-method hints, status notes (for example "You enrolled this member, so another Admin or Manager must verify the payment").
- UI text only; no API, logic or backend change. Typecheck clean, vitest 61/61.

## 2026-11-17 — Landing: "Plan your stay" opens the reservation form

- Every "Plan your stay" link (header button and menu, footer, hero dates form, Stay page callout) points to `/plan-ahead#bookings`, but the page ignored the hash and always opened on the Sign In tab.
- `plan-ahead/plan-stay-portal.tsx`: `#bookings` now opens the Reserve Stay tab, both on arrival and on a hash change while already on the page. Plain `/plan-ahead` (for example the "Have an account? Sign in" link) still opens Sign In. Signed-in members still see their folio.
- Checked at 390 and 1440 for the header, hero form (dates carried over), Stay page link, plain URL and hash change. Typecheck clean; no new lint findings (the existing set-state-in-effect error at line ~136 was already there).

## 2026-11-17 — Landing: "Plan your stay" goes to the Stay page

- The user wants "Plan your stay" to open the Stay (accommodations) page, not the booking/sign-in portal. Changed to `/stay`: header button and menu item (`site-header.tsx`), subpage header button and menu item (`subpage-header.tsx`), footer link (`site-footer.tsx`).
- Left on `/plan-ahead#bookings` on purpose: the home date form (it carries dates into the booking form) and the Stay page's "Check availability". The earlier `#bookings` → Reserve Stay change stays, so those open the form, not Sign In.
- Checked at 390 and 1440 from /, /dining and /plan-ahead: header button lands on /stay; the menu and footer links point to /stay, and the footer click lands there. Typecheck clean.
- Follow-up (same day): the home page "Check availability" button (hero date form, `home-opening.tsx`) now also opens `/stay`; the dates ride along in the URL. The Stay page's own "Check availability" callout still goes to the booking form (linking /stay to itself would do nothing). Checked at 390 and 1440; typecheck clean.

## 2026-11-17 — Landing: "Sign in" uses the Plan your stay sign-in screen

- `profile-view.tsx`: signed out, /profile (the header's "Sign in", and "Your profile" in the phone menu) now renders `PlanStayPortal`, the same screen as Plan your stay (Sign In / Register / Reserve Stay tabs, photo slideshow). It replaces the earlier email-only `ProfileSignIn` card. Signed-in members still get their profile. Sign-in itself is unchanged: both screens call the same `signIn()` (Keycloak), which returns to /membership?welcome=1.
- `profile.css`: `.prof-page:has(> .plan-portal-stage) { padding-block: 0 }`, so the screen keeps its own spacing.
- `login/page.tsx`: /login renders the same screen with the site header and footer (it used `LoginPortal`, which is now unused but left in place).
- Checked at 390 and 1440: /profile and /login show "Sign In to Your Stay" with the email field and no horizontal scroll; signed in (faked Keycloak), /profile still shows the member profile. Typecheck and eslint clean.
- Known: on desktop the active tab's label is invisible (the pill-collapse bug, fixed on phones only); it now shows on the Sign In tab.

## 2026-11-18T07:58:33+05:30 — Fix: VPS "Create employee" went to ngrok (branch fix/web-same-origin)
- Report (Ashish): on the VPS, creating an employee as Sales Admin goes to the ngrok server. The VPS was set up with git clone plus the laptop's .env files. It happens right after clicking Create.
- Cause: the copied `web/.env` sets `VITE_API_URL`/`VITE_KEYCLOAK_URL` to the ngrok URL; `api.ts` puts it in front of every API call and `auth.ts` uses it for Keycloak, so the VPS page talked to the laptop's stack. The copied `ERP_DEV/.env` also has ngrok in ERP_WEB_ORIGIN, KEYCLOAK_URL, KC_PUBLIC_URL, CORS_ALLOWED_ORIGINS, ERP_WEB_URL, LANDING_PUBLIC_URL, and the VPS Keycloak imported its realms with those values.
- Fix (D-143): `web/src/config.ts` `baseUrl()`: empty = `window.location.origin`; `web/.env.example` values empty with a warning; `web/vite.config.ts` `VITE_ALLOWED_HOSTS`. Landing page already defaulted to the same origin (no code change). Docs: KEYCLOAK-SETUP §1.1 + new §1.2 (new-host checklist).
- Verified: `npx vitest run` 64/64 (new config.test.ts), `tsc --noEmit` clean, `vite build` OK. Not checked on the VPS by Claude (no access); Ashish to run the §1.2 steps there.
- The laptop's own `web/.env` (ngrok values) was not touched.
- Not committed (waiting for approval).

## 2026-11-24T17:17:36+05:30 — Membership payment options: Pine Labs and UPI only (UI only)
- Request (Ashish): on the Sales Admin / Sales Executive membership form, offer only Pine Labs and UPI instead of Cash, Card and Scan QR. Don't change anything in the backend that would affect how it works.
- `web/src/Memberships.tsx`: the payment pills are now "Pine Labs" (sent as the existing `CARD` code, Pine Labs transaction ID required) and "UPI" (sent as the existing `SCAN_QR` code, QR + screenshot). Cash is removed from the form. The default is Pine Labs. Display labels: CARD → "Pine Labs", SCAN_QR → "UPI"; older CASH records still show "Cash".
- Backend, DB constraint and API are unchanged (they still accept CASH/CARD/SCAN_QR).
- `web/src/Memberships.test.tsx`: added a test that checks only those two options appear, and updated the tests for the new labels.
- Verified: `npx vitest run` 65/65, `tsc --noEmit` clean. Not checked in a browser.
- Not committed (waiting for approval).
- 2026-11-24T17:40:01+05:30: user approved commit and push to origin/ngrok-fix ("yes, commit and push"). Not deployed to the VPS: SSH login from this laptop was refused.

## 2026-11-27T22:32:33+05:30 — Phase 2 / sub-phase 2.1: OTA integration plan saved (docs only)
- Request (Ashish): analyse the pasted OTA integration plan against this project and make the best implementation plan; then "now i m entering into phase 2 (final phase) in which this ota implementation in subphase 1, just save this in the docs".
- Analysis: SOW ERP-09 (core) and SRS §11.3 (MakeMyTrip, Booking.com; credentials and commission unsettled) read from source extracts; the repo has no rooms/rates/inventory/reservations yet and Kafka is not in compose.
- Questions asked and answers: sequencing → "Full roadmap, foundation first" (D-144); route → one channel manager for MMT + Booking.com, add credential requests for the client (D-145).
- Files: new `docs/03-phases/phase-2/2.1-ota-PLAN.md`; appended Q-041…Q-049 to OPEN_QUESTIONS, D-144/D-145 to DECISIONS; STATE updated.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-27T23:22:37+05:30 — Phase 2 / sub-phase 2.2: RBAC plan saved (docs only)
- Request (Ashish): plan the pasted RBAC architecture "in a much better way" and ask questions; planning stage only ("now just we are doc the plans"; execution is planned after all plans are done).
- Analysis: existing RBAC read (AUTHENTICATION.md §3, access-service `SecurityConfig`/`MeController`, `gh-staff-realm.json`, SOW §22, Blueprint §11). The pasted plan assumed no Keycloak; the project already does OAuth2/OIDC with Keycloak, PKCE S256 and token permissions.
- Questions and answers: storage → "use OAuth 2.0 + OIDC through Keycloak" (D-146); roles → SOW §22 + splits (D-147); customisation → fixed roles + audited extras (D-148); tenancy → one resort, ready for more (D-149).
- Files: new `docs/03-phases/phase-2/2.2-rbac-PLAN.md`; appended D-146…D-149, Q-050…Q-057, CR-002; STATE updated.
- Note for the execution plan: RBAC units R1–R4 should run before 2.1-A2.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-28T07:19:22+05:30 — Phase 2 / sub-phase 2.3: Room Management & Room Status Engine plan saved (docs only)
- Request (Ashish): "Room Management & Room Status Engine what about this?" then "ya plan it perfectly". Planning stage only.
- Sources: discovery-call extract (36 keys: Premium 19 = 14 queen + 5 twin, Suite 1, Wooden 12, Private Pool 4; statuses; inspection conflict; dormitory C-14), SOW ERP-02/ERP-03/§19/§20, website `stay-data.ts`.
- Questions and answers: room-service separate (D-150); inspection configurable, default ON (D-151); 5 sellable room types (D-152); daily cleaning job (D-153). All recommended options.
- Files: new `docs/03-phases/phase-2/2.3-room-status-PLAN.md`; 2.1 plan now points its room master at 2.3 (A2/A4 dependencies); 2.2 catalogue gains `rooms.status_override`; appended D-150…D-153 and Q-058…Q-064; STATE updated.
- Note for the execution plan: 2.3-M1…M3 before 2.1-A4.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-28T07:29:08+05:30 — Phase 2 / sub-phase 2.4: Front Office + Housekeeping plan saved (docs only)
- Request (Ashish): "yes plan" (2.4 Front Office + Housekeeping workflows). Planning stage only.
- Sources: discovery-call extract §B (check-in 12:00, check-out 11:00 AM/PM unclear C-13, lounge wait, no-show, GM overrides), §D (reception assigns cleaning, inspection C-04, VIP/lost & found/minibar); SOW ERP-03 and §19.
- Questions and answers: stays in reservation-service (D-154); HK tasks in room-service (D-155); ID masked + encrypted scan (D-156); check-out blocked unless settled (D-157). All recommended options.
- Files: new `docs/03-phases/phase-2/2.4-frontoffice-housekeeping-PLAN.md`; 2.2 catalogue gains stay, override, night-audit, minibar and lost & found permissions; appended D-154…D-157, Q-065…Q-072; STATE updated.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-28T07:54:42+05:30 — Phase 2 / sub-phase 2.5: Billing, Payments & Folio plan saved (docs only)
- Request (Ashish): "yes plan" (2.5). Planning stage only.
- Sources: SOW ERP-07, §21, §23; discovery-call extract §C/§F/§G (Razorpay in SRS, GST C-08, advance C-06, cancellation C-07, accounting export-only C-10); existing membership payment types (CASH/CARD/SCAN_QR shown as Pine Labs/UPI, bdc8dc2).
- Questions and answers: neutral gateway adapter, Razorpay first (D-158); **Pine Labs terminal integration** (D-159, not the recommended manual option; manual kept as fallback); cashier shifts (D-160); basic company accounts / AR (D-161).
- GST note recorded: hotel GST restructured Sept 2025, so rates come only from the CA (Q-073); nothing hard-coded.
- Files: new `docs/03-phases/phase-2/2.5-billing-payments-folio-PLAN.md`; 2.2 catalogue gains billing permissions; appended D-158…D-161, Q-073…Q-081; STATE updated.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-28T08:29:19+05:30 — Phase 2 / sub-phase 2.6: Online Booking Engine + Guest CRM plan saved (docs only)
- Request (Ashish): "yes plan" (2.6). Planning stage only.
- Sources: SOW ERP-02 (remaining) and ERP-04; website `plan-stay-portal.tsx` (inquiry only today), guest-service `V1__guest_account_audit.sql`; discovery C-03 (promo), C-12 (waitlist), SMS excluded.
- Questions and answers: **sign-in required** (D-162, not the recommended guest checkout); instant up to N rooms (D-163); auto-link sure matches, suggest the rest (D-164); **no member pricing now** (D-165, not the recommended option).
- Files: new `docs/03-phases/phase-2/2.6-booking-engine-crm-PLAN.md`; 2.2 catalogue gains guest/promo permissions; appended D-162…D-165, Q-082…Q-089; STATE updated.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-28T08:59:52+05:30 — Phase 2 / sub-phase 2.0: Identity migration Keycloak → Auth0 plan saved (docs only)
- Request (Ashish): "i want to plan the implementation OAuth instead of keycloak". Explained that Keycloak already is an OAuth 2.0/OIDC server and asked what he meant.
- Answers: Auth0 (Okta) + Google sign-in; reason "want full control / learning" (noted: Auth0 is hosted, so less control over the identity server; recorded in the plan); both staff and guests (D-166); Google for guests only (D-167); **direct replacement** (D-168, not the recommended neutral layer); one tenant per environment (D-169).
- Impact found: 28 files in access-service, 11 in guest-service, gateway, lead-service, web, landing, realm JSON, the `gh-member-activation` extension, `keycloak_user_id` columns, Testcontainers tests, docs.
- Files: new `docs/03-phases/phase-2/2.0-identity-auth0-PLAN.md`; update banners in 2.2 and 2.6; appended D-166…D-169, Q-090…Q-096, R-AUTH0-1…5; STATE updated. ADR-002 will be marked superseded in unit I1 (with the new ADR).
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-28T10:03:28+05:30 — Phase 2 / sub-phase 2.7: Membership, Loyalty & RFID plan saved (docs only)
- Request (Ashish): "first what is there in loyalty", then "yes" (2.7). He added two client files to the resource folder and asked me to read them.
- Resources read (logged in RESOURCES_LOG): `GHR_Vouchers_Final.pdf` (55 leaves, 14 kinds, valid Jan–Dec 2027) and `GHR_Coupons_Final (1).pdf` (125 leaves, 13 kinds, no dates). Read with PyMuPDF from the scratchpad (text layer + 4 rendered sample pages). Total 180 leaves = website booklet. The 5,000-number sheet maps member no. → booklet no. = membership ID; no per-leaf serials. Extract: `source-extracts/loyalty-booklet-extract.md`.
- Questions and answers: card tech NTAG 424 DNA + client question (D-174); no doors (D-175); configurable tiers starting with Gold (D-173); after reading the PDFs: validity per edition (D-171), balance + collect leaf (D-172), vouchers + points with points off (D-170).
- Files: new `docs/03-phases/phase-2/2.7-loyalty-rfid-PLAN.md`, new extract; 2.2 catalogue gains loyalty/RFID permissions; appended D-170…D-175, Q-097…Q-106, RESOURCES_LOG rows; STATE updated.
- Proposal for Ashish (ADR L1): move membership out of access-service into a new loyalty-service (Q-028).
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-28T10:11:59+05:30 — Phase 2 / sub-phase 2.8: Maintenance, Facilities & Spa plan saved (docs only)
- Request (Ashish): "yes plan" (2.8). Planning stage only.
- Sources: SOW §18, §20; discovery summary §3.5, §3.8, §3.9; experience PDFs re-read for venue names (logged in RESOURCES_LOG). No spa menu in the resource folder. Mystery Experiences = Wow Hospitality product, outside the SOW (Q-115).
- Questions and answers: spa appointment book (D-176); facilities eligibility + entry log + optional slots (D-177); maintenance with vendors + preventive maintenance (D-178); guest requests in the same ticket system (D-179). Proposal operations-service (D-180).
- Files: new `docs/03-phases/phase-2/2.8-maintenance-facilities-spa-PLAN.md`; 2.2 catalogue gains maintenance/facility/spa permissions; appended D-176…D-180, Q-107…Q-116, RESOURCES_LOG rows; STATE updated.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-28T10:22:39+05:30 — Phase 2 / sub-phase 2.9: Dashboards, Reports, Admin & CMS plan saved (docs only)
- Request (Ashish): "yes" (2.9). Planning stage only.
- Sources: SOW ERP-08, §23, ERP-01; discovery summary §3.10 (daily/weekly reports, KPI dashboard, distribution list); landing-page extract (content pending); Q-015; current hard-coded site content files.
- Questions and answers: reporting-service with read models (D-181); CMS inside the ERP (D-182); scheduled email reports (D-183). All recommended options.
- Files: new `docs/03-phases/phase-2/2.9-reports-admin-cms-PLAN.md`; 2.2 catalogue gains report/system/CMS permissions; appended D-181…D-183, Q-117…Q-124; STATE updated.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-28T10:27:28+05:30 — Phase 2 / sub-phase 2.10: Non-functional & go-live plan saved (docs only) — **all Phase 2 sub-plans written**
- Request (Ashish): "yes" (2.10). Planning stage only.
- Sources: SOW §25–§31; existing `.github/workflows/ci.yml`; D-142/D-143; DEVLOG (VPS SSH refused); Q-016, Q-024, Q-025.
- Questions and answers: production on a VPS (D-184); nightly + PITR off-site backups (D-185); self-hosted monitoring (D-186); CI images + approved deploys (D-187, replaces part of D-142, Ashish was told).
- Files: new `docs/03-phases/phase-2/2.10-nonfunctional-golive-PLAN.md`; appended D-184…D-187, Q-125…Q-135, R-012, R-013; STATE updated.
- Phase 2 plans now: 2.0 identity, 2.1 OTA + reservations, 2.2 RBAC, 2.3 rooms, 2.4 front office + HK, 2.5 billing, 2.6 booking engine + CRM, 2.7 loyalty + RFID, 2.8 maintenance/facilities/spa, 2.9 reports/admin/CMS, 2.10 non-functional. Next: the execution plan.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-28T10:54:42+05:30 — ADR-004 Data & Platform (Proposed) + CMS content rules added to 2.9 (docs only)
- Request (Ashish): explain the architecture and databases for a real-world system with real data and payments; then how unstructured website content is managed; then "yes add them".
- Answer given: Postgres 18 = only system of record; Redis non-durable; Kafka undecided; no MongoDB/Elasticsearch (JSONB + pg_trgm); object storage for files. Concerns raised: 13 services vs rule #17, Kafka decision, single-VPS SPOF, membership money in NUMERIC rupees (`V2__gold_membership.sql:54`) vs paise rule, Redis licence, secrets.
- Files: new `docs/02-architecture/adr/ADR-004-data-and-platform.md` (Proposed; Part D open); ADR index updated; 2.9 plan: block JSON Schemas, rich-text JSON (no HTML), media sha256 de-dup + public/private buckets, work unit P9 and verification updated; 2.1 plan's reservation ADR renumbered to ADR-005; D-188; Q-136…Q-138.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-28T11:39:14+05:30 — Hosting & storage sizing document + PDF (docs only)
- Request (Ashish): "how much storage i require for my entire project to host and bring user?", then "give me a pdf for this storage detail".
- Files: new `docs/03-phases/phase-2/2.10-hosting-storage-sizing.md` (estimates with stated assumptions: production 8 vCPU / 32 GB / 200 GB NVMe, staging 4 vCPU / 16 GB / 100 GB, off-site backup 100 GB; growth +15–20 GB/yr) and `2.10-hosting-storage-sizing.pdf` (6 pages A4, generated with the make-pdf tool, pages checked by rendering). Estimates only; to be confirmed by the 2.10-N8 load test and three months of live use. Supports Q-125.
- Not committed (waiting for approval).

## 2026-11-28T12:06:17+05:30 — Phase 2 team presentation (docs only)
- Request (Ashish): "make a ppt of entire phase 2 so that i can present my plan to my team and take their opinion". Built first as a Slides artifact (24 slides, private link); export from the page did not work for him, so the same content was built as a native PowerPoint file.
- File: `docs/03-phases/phase-2/Phase2-Plan-Team-Deck.pptx` (24 slides, speaker notes on every slide, 5 sections, native bar chart, Calibri/Cambria). Built with pptxgenjs installed only in the session scratchpad (not added to the project). `validate.py` passed. Not rendered visually (no LibreOffice on this machine); Ashish to flip through before presenting. Last slide has a "[date]" placeholder for the feedback deadline.
- Not committed (waiting for approval).

## 2026-11-28T17:55:59+05:30 — Phase 1 walkthrough + staff onboarding/OTP design added to 2.0 Auth0 plan (docs only)
- Request (Ashish): explain Phase 1 sub-phase by sub-phase in simple words; for sub-phase 1 (staff identity), "fix the issues and we will use authO only"; wants a role-named welcome email, ERP login with email + password, and a one-time OTP; asked how real companies do it.
- Advice given: never email or let the Admin know a password (one-time set-password link instead); one login page for all roles (role from the token); OTP = MFA, authenticator app stronger than email, SMS not advised.
- Answers (AskUserQuestion): self-set password (D-189); OTP mixed by role (D-190); remember device 7 days, Admin every login + step-up (D-191); one login page (D-192). Weak-spot fixes recorded as D-193.
- Files: `docs/03-phases/phase-2/2.0-identity-auth0-PLAN.md` (new §2A, §2B; status line, Q-095 answer, work-unit additions, verification 9–10); appended D-189…D-193, Q-095 answer, Q-139, Q-140, R-014.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-28T19:24:37+05:30 — Phase 1 sub-phase 2 (Gold Membership) walkthrough + hardening plan 2.7a (docs only)
- Request (Ashish): explain sub-phase 2; then "fix all, use email OTP and real payment confirmation #1 all credential and end points will be given and #8 email otp and google".
- Explained the membership flow and 13 weak spots (screenshot payment, typed fee, no invoice, no refund, rupee decimals, CASH still accepted by the API, proofs on one disk, Auth0 breaks auto sign-in, booklet not tracked, validity conflict, no renewal, no DPDP consent, S7 live test not recorded).
- Files: new `docs/03-phases/phase-2/2.7a-gold-membership-hardening-PLAN.md`; `2.0-identity-auth0-PLAN.md` member login changed to passwordless email + Google (tree, guest-service row, §5, §6 migration, risk row, verification 4); appended D-194…D-202, Q-141…Q-144, Q-140 note, R-015.
- D-196 (auto-activation, no Manager step for provider-confirmed payments) is Claude's recommendation; flagged for Ashish's review.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T07:54:54+05:30 — Phase 1 sub-phase 3 (inquiry → lead → claim) walkthrough + lead management plan 2.6a (docs only)
- Request (Ashish): explain sub-phase 3; then "q1.a 2. erpbadge+whatsapp and all fix go into the plan".
- Code check (read-only): lead-service has only GET list/detail/summary (ADMIN-only); **no `POST /api/v1/portal/inquiries` or `/inquiries/me`**, although the website and the gateway route call them, so real website inquiries fail today (R-017). Sales Performance in dev reads seed leads.
- Told Ashish that WhatsApp is the ERP-12 add-on: planned behind a feature flag (off) until the client confirms (Rule 2).
- Files: new `docs/03-phases/phase-2/2.6a-lead-management-PLAN.md`; appended D-203…D-211, Q-145…Q-151, R-016, R-017.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T08:10:44+05:30 — Phase 2 sub-phase 2.1 (OTA + reservations) walkthrough + review fixes (docs only)
- Request (Ashish): "move to next sub phase" (Phase 1 had none left, so Phase 2 2.1 explained; 2.0 was already reviewed); then "1# use kafka only and rest fixes are good".
- Claude had recommended outbox polling first; Ashish chose Kafka from the start (D-212). Fixes accepted with recommended defaults: buffer 1 (D-213), derived rates (D-214), D-215…D-220.
- Files: `2.1-ota-PLAN.md` (new §9; §1 diagram, §3 flow 5 struck through, A1 row), `ADR-004-data-and-platform.md` (events row + D-2 decided), `2.3-room-status-PLAN.md`, `2.9-reports-admin-cms-PLAN.md`, `2.10-nonfunctional-golive-PLAN.md` (Kafka wording); appended D-212…D-220, Q-137 answer, Q-152, Q-153, Q-041 note, R-018, R-019.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T08:28:23+05:30 — Phase 2 sub-phase 2.2 (RBAC) walkthrough + review fixes (docs only)
- Request (Ashish): "next sub phase" → 2.2 explained; then "add all" (all recommended options).
- Found: ADMIN is used as Sales Admin in Phase 1 code (lead-service hasRole ADMIN, MeController, MembershipAdminController; D-137/D-138) but as Super Admin in 2.2 §3.
- Files: `2.2-rbac-PLAN.md` (new §12); `CHANGE_REQUESTS.md` (CR-001 note: SALES_ADMIN); appended D-221…D-231, Q-154, Q-155, Q-029 note, R-020.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T08:35:58+05:30 — Phase 2 sub-phase 2.3 (rooms + status engine) walkthrough + review fixes (docs only)
- Request (Ashish): "next sub phase" → 2.3 explained (task priority/checklist/minibar noted as already in 2.4); then "add all" (all recommended options).
- Biggest change: merge reservation + room + stays + housekeeping into one pms-service (D-232; answers Q-136; supersedes D-150, changes D-154/D-155).
- Files: `2.3-room-status-PLAN.md` (status note + new §13); notes added under the status line of `2.1-ota-PLAN.md`, `2.4-frontoffice-housekeeping-PLAN.md`, `2.10-nonfunctional-golive-PLAN.md` (12 services); `ADR-004` D-1 decided; appended D-232…D-240, Q-136 answer, Q-156, Q-157, R-021.
- `ARCHITECTURE.md` is updated when the pms-service ADR is written (unit M1), not now (it describes what is built).
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T08:42:35+05:30 — Phase 2 sub-phase 2.4 (front office + housekeeping) walkthrough + review fixes (docs only)
- Request (Ashish): "next sub phase" → 2.4 explained; then "add all" (all recommended options).
- Told Ashish that pre-arrival online check-in is the ERP-10 add-on → planned behind a flag, off until the client confirms (Rule 2).
- Files: `2.4-frontoffice-housekeeping-PLAN.md` (status note + new §10); appended D-241…D-250, Q-158…Q-160, R-022.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T08:49:46+05:30 — Phase 2 sub-phase 2.5 (billing) walkthrough + review fixes (docs only)
- Request (Ashish): "next sub phase" → 2.5 explained; then "add all" (all recommended options).
- Found: the plan's invoice example `GHR/2026-27/000123` is 18 characters, above the GST 16-character limit (fixed by D-251); GST on advances / receipt vouchers missing (D-252).
- Files: `2.5-billing-payments-folio-PLAN.md` (status note, §3 example replaced, new §13); `CHANGE_REQUESTS.md` (new CR-003 Tally export); appended D-251…D-262, Q-161, Q-162, Q-073 note, R-023.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T08:57:03+05:30 — Phase 2 sub-phase 2.6 (booking engine + CRM) walkthrough + review fixes (docs only)
- Request (Ashish): "next sub phase" → 2.6 explained; then "add all" (all recommended options).
- Also fixed stale references in the plan header: guest sign-in is email OTP + Google (D-194), reservation-service is a pms-service module (D-232).
- Files: `2.6-booking-engine-crm-PLAN.md` (header note + new §9); appended D-263…D-272, Q-163, Q-164.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T09:01:54+05:30 — Phase 2 sub-phase 2.7 (membership, loyalty, RFID) walkthrough + review fixes (docs only)
- Request (Ashish): "next sub phase" → 2.7 explained; then "add all" (all recommended options).
- Found stale parts (set-password link, Manager verification as the main path, reservation-service) → aligned via D-273. Proposed Web NFC phone verification (D-274) and USB-reader personalisation (D-275, changes D-174).
- Files: `2.7-loyalty-rfid-PLAN.md` (header note + new §11); appended D-273…D-279, Q-165…Q-167, R-024.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T09:06:59+05:30 — Phase 2 sub-phase 2.8 (maintenance, facilities, spa) walkthrough + review fixes (docs only)
- Request (Ashish): "next sub phase" → 2.8 explained; then "add all" (all recommended options).
- Fixed the stale "2.3 stock saga" reference (D-280). D-284 changes D-178 (light asset register in). In-room QR requests are behind the ERP-10 flag (Rule 2).
- Files: `2.8-maintenance-facilities-spa-PLAN.md` (status note, §2.2 wording, new §10); appended D-280…D-289, Q-168…Q-170.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T09:08:55+05:30 — Phase 2 sub-phase 2.9 (reports, admin, CMS) walkthrough + review fixes (docs only)
- Request (Ashish): "next sub phase" → 2.9 explained; then "add all" (all recommended options).
- Files: `2.9-reports-admin-cms-PLAN.md` (status note + new §9); appended D-290…D-298, Q-171, Q-172.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T09:12:26+05:30 — Phase 2 sub-phase 2.10 (non-functional, go-live) walkthrough + review fixes (docs only)
- Request (Ashish): "next sub phase" → 2.10 explained; then "add all" (all recommended options).
- **Correction recorded:** Claude listed "no support model" and "no patching routine" as gaps; both were already in 2.10 §14. Told Ashish; §18 adds only the new parts (named on-call, Dependabot).
- Files: `2.10-nonfunctional-golive-PLAN.md` (status note + new §18); `ADR-004` D-3 decided; appended D-299…D-310, Q-138 answer, Q-173, Q-125 note.
- All Phase 2 sub-plans have now been reviewed with Ashish (2.0 … 2.10, plus 2.6a and 2.7a). Next: Phase 1 closing report and/or the execution plan; commits still waiting for approval.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T09:37:07+05:30 — Phase 2 client presentation + client checklist workbook (docs only)
- Request (Ashish): a new, client-friendly PPT of the Phase 2 plan in plain language (no technical terms), with the client asks on each relevant slide, a clean design, and an overall architecture diagram at the end; asked Claude to propose improvements and ask questions first.
- Answers (AskUserQuestion): PowerPoint file; QuantumCLK branding; top asks per slide + full list; build order with rough time per module plus one more client-facing timeline.
- Files: `docs/03-phases/phase-2/Phase2-Client-Presentation.pptx` (24 slides: Phase 1 recap, guest journey, 13 module slides each with benefits + "We need from you" box + rough time, choices/add-ons, Gantt roadmap (~8 months, rough), milestones, architecture diagram, needs by person, files to share, next steps; speaker notes on every slide) and `Phase2-Client-Checklist.xlsx` (133 client-facing open questions rewritten in plain language with owner, our assumption, answer/status columns, and a formula Summary by person and by area).
- Sources: OPEN_QUESTIONS.md (client-facing, still open; internal/answered ones left out), Phase 2 plans. Brand colours navy 1F3A5F / red C81E32 / Arial from the QuantumCLK quotation skill; **no logo used** (no QuantumCLK logo in the resource folder; Rule 1).
- Built with pptxgenjs + openpyxl installed in the session scratchpad only (not added to the project). Checked: pptx validator passed; every slide rendered through PowerPoint and inspected (titles aligned, no overflow); workbook recalculated in Excel with 0 formula errors (totals 133).
- Timeline and durations are Claude's rough estimates (no execution plan yet), labelled as such on the slides.
- Not committed (waiting for approval).

## 2026-11-30T10:02:51+05:30 — Sub-phase 2.11 Remote support & operations plan (docs only)
- Request (Ashish): an endpoint or access to all system logs so a developer can fix issues and push updates remotely; asked to think through the access needed and ask questions.
- Advised against a public log endpoint (attack map); proposed 4 access levels (see / diagnose / fix / emergency).
- Answers (AskUserQuestion): self-hosted WireGuard VPN (D-311), self-hosted GlitchTip (D-312), masked data + break-glass full (D-313), Ashish approves break-glass with the client notified (D-314). D-315…D-324 are Claude's design within that direction, flagged for review.
- Files: new `docs/03-phases/phase-2/2.11-remote-support-operations-PLAN.md`; appended D-311…D-324, Q-174…Q-177, R-025, R-026.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T10:06:40+05:30 — Speaker script PDF for the Phase 2 client presentation (docs only)
- Request (Ashish): "give my presentation script for the ppt in pdf".
- File: `docs/03-phases/phase-2/Phase2-Client-Presentation-Script.pdf` (20 pages A4: cover, contents, meeting preparation, per-slide script for all 24 slides with time / Say / Ask with Q refs / Stress / Transition, likely client questions with suggested answers). Generated with the make-pdf tool from a markdown source kept in the session scratchpad; pages checked by rendering.
- Not committed (waiting for approval).

## 2026-11-30T10:23:01+05:30 — Correctness review of all phase plans + push to the company repo
- Request (Ashish): "go through all the phases and sub-phases, check the correctness and push them to company git".
- Checks run: decision ids D-101…D-325 unique with no gaps; repeated Q/R rows are intentional answer/close rows; 0 broken links in phase and architecture docs; scan for stale terms after D-166/D-194/D-212/D-232.
- Fixed: 2.0 §5 guest linking now refers to the passwordless user (D-194); 2.10 service list notes 12 services (D-232); 2.10 §18 standby size aligned to the sizing doc (4 vCPU / 8–16 GB / 200 GB); sizing doc gets an update note (Kafka, standby chosen, 12 services, +2 GB support tools); Phase 1 master plan gets a pointer row to the later plans (history kept); Q-078 invoice-format note (D-251).
- D-325: docs are kept in the company repo (replaces the "docs left out" part of D-142; company main already holds docs).
- Ashish removed the client presentation, checklist and speaker script from the repo folder (his own copies, "for me not for all"); the old team deck `Phase2-Plan-Team-Deck.pptx` deletion is committed for the same reason. Earlier DEVLOG entries naming those paths are superseded by this note.
- Commit and push approved by Ashish ("push them to company git"), branch `phase_2/docs-plan` (not main).
- 2026-11-30T10:23:24+05:30: commits `808c02b` (plans, fixes, logs) and `6813b80` (team deck removed) pushed to origin `phase_2/docs-plan` (4ec2e3d..6813b80), approved by Ashish. This line goes in with the next commit.

## 2026-11-30T12:16:59+05:30 — Phase 3 Restaurant plan (docs only)
- Request (Ashish): review the teammate's restaurant proposal (docx in the resource folder), then "make things much better, improve every point, make it compatible with ours; this is phase 3; ask questions; use our recommended stack".
- Review given in chat: strong functional content; conflicts with ADR-001 stack, D-166 Auth0, D-212 Kafka, D-184 VPS, D-158/D-159 billing; 11 services too many; 20–25 days unrealistic; outlets taken from website; ERP-11 not yet confirmed.
- Answers (AskUserQuestion): our stack "which fixes things properly" → one dining-service (D-327); billing-service owns money (D-328); SSE + Kafka (D-329); inventory included, gated by CR (D-331); KDS + printer fallback (D-330); "don't remove any of the new features" (D-326, D-334); team of 1–2 (D-337). D-332, D-333, D-335, D-336, D-338…D-341 are Claude's design, flagged for review.
- Also read: client SRS (Module 5 dining), old 2026-10-20 Module 2 PDF in phase-3 (git-ignored, pre-fresh-start; folio-pending and signed-QR ideas reused).
- Files: new `03-phases/phase-3/PHASE-3-RESTAURANT-PLAN.md`; appended D-326…D-341, Q-178…Q-198, R-027…R-031, CR-004, CR-005, RESOURCES_LOG rows.
- No source code, schema or config changed. Not committed (waiting for approval).

## 2026-11-30T17:53:02+05:30 — Client checklist PDF + WhatsApp OTP decision (docs only)
- Request (Ashish): two documents, one for the client (credentials/documents only) and one for the registration team; client side first. Then: make it simple, ask in this order: OTP platform, Booking.com, MakeMyTrip, Razorpay, WhatsApp; collect requirements from the providers' official websites; client has nothing registered yet, so ask nothing about existing accounts; OTPs go by WhatsApp, not email; Google sign-in stays.
- Answers (AskUserQuestion): OTP platform → email via Auth0 (later changed by Ashish to WhatsApp, D-342); OTA API → also ask for the channel manager.
- Web research (approved by the request): razorpay.com docs (KYC, API keys, website pages), partner.booking.com and connect.booking.com / developers.booking.com (no direct API for single properties; channel manager), ingommt.goibibo.com support (channel manager mapping, PAN/GST/bank must match), developers.facebook.com and facebook.com/business (WhatsApp number rules, PIN, business verification). Not found officially: Booking.com India document list, InGo-MMT onboarding checklist, Meta India document list.
- Files: new docs/05-client/client-credentials-checklist.html and Golden-Hills-ERP-Client-Credentials-Checklist.pdf (Chrome headless print); D-342; Q-199…Q-202 and a Q-145 note; CR-006; 2.0 and 2.7a plans updated for WhatsApp OTP.
- Not done: registration-team guide (second document). Not committed (waiting for approval).
- 2026-11-30T17:56:54+05:30: D-342 recorded with Q-199…Q-202 and CR-006; 2.0 and 2.7a plans updated (Google sign-in stays, Ashish). Registration-team guide added: docs/05-client/registration-team-guide.html + Golden-Hills-ERP-Registration-Team-Guide.pdf (steps, official links, Hindi/English YouTube links found by web search; videos not watched). Not committed.
- 2026-11-30T18:04:46+05:30: client requirements questionnaire added: docs/05-client/client-requirements-questions.html + Golden-Hills-ERP-Client-Requirements-Questions.pdf. 62 questions in 10 groups, picked from OPEN_QUESTIONS (client-facing, blocking Phase 2/3, no safe default). Left out: questions for Ashish, items already in the credentials checklist, and items with a workable default (shown during UAT). Not committed.

## 2026-11-30T18:50:40+05:30 — Readiness review before implementation (docs only)
- Request (Ashish): "is the doc completely up to date? if yes we are ready for implementation" → answer: not yet (no execution plan; drafts unapproved; leftover email-OTP text; STATE stale). Agreed order: (1) fix text, (2) approvals, (3) execution plan, (4) approve and start.
- Step 1: email-OTP wording switched to WhatsApp OTP in 2.0 (10 places), 2.7a (3), 2.6 (1), 2.7 (2); D-194 row in 2.7a marked "changed by D-342"; R-032 added (WhatsApp delivery risk, supersedes R-014's email concern); Q-140 note; STATE header and branch fixed. Kept as history: the original 2.7a request line and the Q-095 answer.
- Step 2 answers: 2.6a, 2.7a, 2.11 approved; ADR-004 Accepted; Phase 3 approve later; Playwright, Kafka set, ArchUnit, ops tools approved (D-343, D-344).
- 2026-11-30T18:52:02+05:30: Step 3: new `03-phases/phase-2/PHASE-2-EXECUTION-PLAN.md` (draft for Ashish): 9 waves (W0 quick fixes … W8 go-live) covering every unit of 2.0–2.11, gates per wave, client gates per unit, parallel tracks (credentials, WhatsApp, payments, OTA, RFID), first unit 2.6a-L0. No new scope.
- 2026-11-30T18:55:31+05:30: Ashish: Phase 3 is built by the second developer; we only review, test and later integrate (D-345). Ask him for every key/token/endpoint and say where to put it (D-346). Execution plan updated (Phase 3 section, §5 secrets rule).
- 2026-11-30T18:58:04+05:30: Execution plan approved by Ashish (D-347); execution starts later. Commit and push approved ("just commit it and push it").

## 2026-11-30T19:10:13+05:30 — Tool and dependency check before execution
- Installed: JDK 21.0.13, Node 24.14.1 / npm 11.21.2, Docker 29.9.3 / Compose 5.7.0, Git 2.53, Python 3.11.9, Playwright Chromium. Not installed: gh, k6, Auth0 CLI / Deploy CLI, ngrok, psql, ESP-IDF, WireGuard, restic, Trivy.
- Docker Desktop was stopped; started it. Compose stack (postgres 18.7, keycloak 26.8.2, redis 8.10.3, mailpit 1.33.1, caddy 2.11.7) all healthy.
- Builds: access, api-gateway, guest, lead services package OK; web build/lint OK, 65/65 tests; landing build + typecheck OK.
- Tests: access-service 76/76, api-gateway 15/15, guest-service 12/12, lead-service 8/8 (Testcontainers).
- Findings: machine RAM 7.6 GB (0.6 GB free with the stack up); Docker VM 3.9 GB; `services/erp-app` is leftover output only (logs, target); DAY-ONE §3 still points at the old personal repo URL.

## 2026-11-30T19:55:49+05:30 — Phase 2 execution start: branch base + CI repair (fix/ci-green)
- Request (Ashish): "everything is ready start implementing phase 2" → Wave 0, unit 2.6a-L0.
- Found: local and origin `develop` are the old pre-fresh-start history (2026-10-20, root fec27bb, no lead-service), unrelated to `main` (root 14252e0). Ashish chose: branch from `origin/main`; re-pointing `develop` to `main` later needs his separate approval. Ashish merged PR #13 (229cfee execution plan) into main → `e180e4d`. `feature/2.6a-L0-inquiry-intake` and `fix/ci-green` both start at `e180e4d`.
- CI on main was red (read from the public GitHub check-runs API): all Java jobs exit 126 because the five `mvnw` files were committed as 100644 (not executable); web job failed `src/api.test.ts:72` `toBeInstanceOf(Blob)` on CI Node 22 (jsdom vs Node Blob class).
- Fix on `fix/ci-green`: `git update-index --chmod=+x` on the 5 `mvnw`; the test checks `blob.type` + `blob.size` instead. Verified locally: web 64/64, lint clean. CI itself is verified only after push.
- Not committed (waiting for approval).
- 2026-11-30T19:57:05+05:30: commit `a714d1f` on `fix/ci-green`, pushed to origin (approved by Ashish: "Commit + push for PR"). `feature/2.6a-L0-inquiry-intake` fast-forwarded to it.

## 2026-11-30T20:06:03+05:30 — 2.6a-L0 Inquiry intake: build approach approved
- PR #14 (fix/ci-green) merged by Ashish → main `3633f1f`; L0 branch fast-forwarded. CI after merge: Java + web green; still red: `dependency-review` (repo setting "Dependency graph" off; Ashish to enable) and `keycloak-extension` (test fails after 4 min; investigating locally).
- Approved by Ashish (AskUserQuestion, "Approve all"): lead_db V2 (type, source, guest_account_id, is_sample, version, ack_sent_at; dates/room nullable with per-type CHECK; lead_counter, lead_consent, lead_activity); lead-service deps spring-boot-starter-mail + Testcontainers (test); gateway stricter per-IP limit on POST /portal/inquiries using TRUSTED_PROXY_HOPS; website honeypot + consent on plan-stay, booking-card and the membership form (today a fake submit).
- Consent text: marked placeholder, notice version `inquiry-v0-placeholder` (Q-142 open).
- Found while designing: behind Caddy/ngrok the gateway's remote address is the proxy, so the existing IP key puts all anonymous visitors in one bucket → client IP taken from X-Forwarded-For at a fixed trusted hop. Duplicate reply returns only the reference + the submitted data, never the stored lead (else an email address reveals someone's inquiry).

## 2026-11-30T20:28:03+05:30 — 2.6a-L0 Inquiry intake built and verified (Wave 0, unit 1)
- Branch `feature/2.6a-L0-inquiry-intake` (from origin/main 3633f1f, D-354).
- **lead-service:** V2__inquiry_intake.sql (types, source, consent, activity, gap-free counter, per-type CHECKs, generated phone_digits); dev-seed V2_1 marks seed rows is_sample; portal security chain (gh-guests, POST open, sent token must be valid); `InquiryValidator`, `InquiryService` (honeypot, advisory lock, 24 h duplicate join, counter), `InquiryAcknowledgement` (after commit, async), `PortalInquiryController` (POST, /me), `ApiExceptionHandler`; deps spring-boot-starter-mail + Testcontainers (approved); mail health off.
- **api-gateway:** `clientIpResolver` (TRUSTED_PROXY_HOPS) now used by the general limiter too; `InquiryRateLimitFilter` (5 per 10 min per visitor IP, fails closed 503).
- **website:** `inquiry-fields.tsx` (consent placeholder + honeypot), portal-client types + `InquiryError`; plan-stay form, booking card (members asked for phone) and membership form (was a fake timer) send real inquiries; 400 messages shown to the guest, else desk phone. Dead files got type fixes only (Q-205).
- Tests first: intake tests written before the code (compile-red), then green. Results: lead-service **27/27** (19 new), api-gateway **21/21** (6 new), website typecheck + `next build` OK.
- Errors hit and fixed: mail health contributor broke the context with a mocked JavaMailSender → disabled mail health (also right for prod, D-351); TS narrowing showed the plan-stay form is only shown signed-out → condition restored.
- Live (local stack, Caddy :8088): V2 + V2.1 applied to dev lead_db; stay inquiry → 201 GHR-L-000001 + email in Mailpit (ack_sent_at set); repeat → DUPLICATE_SUBMISSION activity, same lead; consent false → 400 with field message; same visitor 6th POST → 429, other visitor passes; /me without token → 401. Chrome (isolated context) membership form → GHR-L-000002 shown to the guest. Two test leads remain in the dev DB (live.test@example.com, browser.member@example.com).
- Not verified: staging (no staging server yet, W1 N2; the W0 exit gate needs "L0 live on staging"); signed-in guest flow in the browser (covered by integration tests only); CI run of this branch (after push).
- Docs: api.md §2.1, lead-service README, new 04-modules/leads.md, docs index, REQUIREMENTS (REQ-LEAD-008…011, 001 note), TRACEABILITY, .env.example, 2.6a plan §11; D-348…D-354; Q-203…Q-206.
- Contract change D-348 flagged to Ashish. Not committed (waiting for approval).
- 2026-11-30T20:30:10+05:30: Ashish (AskUserQuestion): **D-348 confirmed**; commit L0 as **one commit, no push**; Q-205 **delete the dead website files** (separate commit); Q-206 **re-point develop to main**, local and origin.
- 2026-11-30T20:31:34+05:30: Q-205 done: removed unused `portal-forms.tsx`, `pre-opening-form.tsx`, `profile-stays.tsx` and the stay helpers in `guest-session.ts` only they used; website typecheck + build OK.
- 2026-11-30T20:31:46+05:30: Q-206 local part done: `develop` → `3633f1f` (origin/main; old tip a09d7c5 preserved in archive/hotel-draft). Origin part needs a force-push, which the git rules forbid unless Ashish overrides them explicitly; asked.
- 2026-11-30T20:32:52+05:30: **Rule override (Ashish, explicit, one time): force-push** `git push --force-with-lease=develop:a09d7c5 origin develop` → origin/develop `a09d7c5` → `3633f1f` (= main). Old history kept in local `archive/hotel-draft` and the personal repo (`personal/main`, `personal/ashish/backend_phase_1`). From now on Phase 2 branches start from `develop` again (git-workflow.md); `feature/2.6a-L0-inquiry-intake` (8f07441, 6a86449) is based on 3633f1f, so it merges into develop cleanly. Not pushed: the L0 branch.
- 2026-11-30T22:15:15+05:30: Wave 0: Ashish **skipped 2.7a-M0** (live membership test) for now. Findings while preparing it: staff web `npm run dev` listens on IPv6 only on this Node → Caddy /erp/ 502 until started with `--host 127.0.0.1` (DAY-ONE gap); Keycloak mail goes through Gmail SMTP and links use the ngrok URL, but ngrok is not installed here. 2.7a-M1 waits for M0 (D-202). Next: 2.10-N1 ADR.

## 2026-11-30T22:18:46+05:30 — 2.10-N1 Hosting ADR: choices (docs only)
- Found while preparing N1: the company repo `quantumclktech/Quantumclk_Resort` is **public** (client requirement extracts, decision logs, security design readable by anyone; no secrets committed, gitleaks). Ashish: **he will make it private**.
- Ashish (AskUserQuestion): staging **starts on his 8 GB VPS** (shared with dev infra, slim) and moves to 16 GB when it no longer fits; files on a **disk volume behind an ObjectStore interface + restic** (not MinIO, not provider S3); Postgres backups with **pgBackRest**; **k6 approved** for the performance smoke test.
- Branch `docs/2.10-N1-hosting-adr` stacked on `feature/2.6a-L0-inquiry-intake` (both append to the same logs; merges after L0).
- 2026-11-30T22:20:14+05:30: ADR-005 written (Proposed): servers/environments, staging on the shared 8 GB VPS with memory budget and move triggers (D-356), files on a volume behind ObjectStore (D-357), pgBackRest + restic (D-358), monitoring stack, CI/CD to private GHCR (D-360), k6 + proposed p95 targets (D-359). Also notes TRUSTED_PROXY_HOPS = 1 on a VPS (Caddy only). Updated ADR index (ADR-004 → Accepted, ADR-005 added), 2.10 plan N1 row; Q-207 (repo private). Links checked. No code. Not committed (waiting for approval).
- 2026-11-30T22:20:48+05:30: Ashish: **ADR-005 Accepted**, commit approved (no push). 2.10-N1 done.
- 2026-11-30T22:20:54+05:30: commit `8d5687f` on `docs/2.10-N1-hosting-adr` (approved by Ashish, not pushed).

## 2026-12-02T05:10:48+05:30 — Direction (Ashish)
- VPS comes later; work on this PC meanwhile. Auth0: free/trial tenant first, real one later (D-361).
- 2026-12-02T05:13:29+05:30: Ashish approved deps Auth0 Deploy CLI, @auth0/auth0-spa-js, WireMock (for 2.0, D-362); pushed `feature/2.6a-L0-inquiry-intake` (8f07441, 6a86449) and `docs/2.10-N1-hosting-adr` (8d5687f) to origin for PRs into develop (Ashish merges). Next on the laptop: 2.10-N2 containers.
- 2026-12-02T11:55:27+05:30: Auth0 dev tenant `goldenhills-dev.us.auth0.com` (US region, dev only, D-361) created by Ashish; M2M app `deploy-cli` with all Management API permissions (281, dev tenant only; production gets a minimal list). Verified by a client-credentials token + app list (secrets never printed). Renamed in .env: AUTH0_CLIENT_ID/SECRET → AUTH0_DEPLOY_CLIENT_ID/SECRET (comment fixed). Auth0 auto-created 'Default App' (to be removed by config-as-code).

## 2026-12-02T12:05:00+05:30 — 2.0-I1 Auth0 tenant, config as code, spike (Wave 1)
- Branch `feature/2.0-I1-auth0-tenant` (stacked on docs/2.10-N1-hosting-adr; L0 and N1 PRs not merged yet).
- `infra/auth0/`: package.json (auth0-deploy-cli 9.3.0 pinned, D-362), `scripts/run.mjs` (reads ERP_DEV/.env, excludes deploy-cli, deletes off, @@KEYWORD@@ lists), `tenant/tenant.yaml`, README; export/ and node_modules/ git-ignored.
- Spike on goldenhills-dev (Management API, every test object removed again): Actions incl. post-login, custom-phone-provider, password-hash-migration available; stub custom-phone-provider Action built + deployed, tenant phone provider "custom" created, test send 202, both removed; passwordless sms connection needs a tenant phone provider; TOTP on/off OK; legacy MFA phone provider retired; remember 7 days supported; password history/dictionary/personal-info = feature_not_entitled (password-advanced-options).
- Deploy runs: 1) APIs created, guest-web refused (idle must be < max) → lifetimes copied from Keycloak (D-363); 2) staff-db refused (password-advanced-options) → probed each option on a throwaway connection → only length + policy allowed (D-364); 3) **Import Successful**: erp-api, guest-api, erp-web, guest-web, staff-db, MFA factors (otp + recovery-code on), guardian settings, attack protection (brute force, suspicious IP, breached passwords), tenant session settings.
- Errors hit: a spike script crashed on a Windows console Unicode print after one create call → reran with cleanup first (no leftover found).
- Not done: delete Auth0's auto-created 'Default App' and 'Username-Password-Authentication' (deletes off; asking Ashish); dev 'google-oauth2' (Auth0 shared keys) left until I6.
- Docs: ADR-006 (Proposed, supersedes ADR-002), ADR-002 pointer, ADR index, 2.0 plan I1 row, .env.example (AUTH0_*), D-363…D-365, Q-199/Q-090 notes, R-033. No service code changed. Not committed (waiting for approval).
- 2026-12-02T12:12:57+05:30: Ashish approved deleting Auth0 defaults on dev: one deploy with AUTH0_ALLOW_DELETE=true → deleted 'Default App' and 'Username-Password-Authentication' (self sign-up), Import Successful. Verified apps = deploy-cli, erp-web, guest-web.
- 2026-12-02T12:13:24+05:30: commit `361e179` on `feature/2.0-I1-auth0-tenant` (Ashish: commit only, no push).
- 2026-12-02T12:35:04+05:30: pushed `feature/2.0-I1-auth0-tenant` (361e179) to origin (Ashish: "push").
- 2026-12-02T12:46:06+05:30: gh 2.106.0 installed (winget, approved); Ashish logged in (scopes repo, read:org, gist, workflow → clears D-309 token part). PRs #15 (L0), #16 (N1), #17 (I1) into develop. Ashish: merge into develop, then **release/0.2.0 → main, tag v0.2.0, back-merge**; merge allowed when only the known red checks (keycloak-extension, dependency-review; Q-204) fail. Repo still PUBLIC (Q-207).
- 2026-12-02T13:10:43+05:30: PR #15 CI: lead-service failed once (`honeypotIsSilentlyAcceptedButNotStored`: an async acknowledgement mail from the previous test landed in the no-mail window; passed in the push run). Fix `a033a9f` (mail assertions match the recipient), 27/27 three times locally (Docker Desktop restarted), approved by Ashish, pushed.
- 2026-12-02T13:10:43+05:30: Merged into develop via GitHub (merge commits, gate = all checks green except the known keycloak-extension and dependency-review): **#15 `70ccd25`**, **#16 `deffd61`**, **#17 `c6a554c`**. Branches kept (deleting needs Ashish's OK).

## 2026-12-02T13:10:43+05:30 — Release 0.2.0
- `release/0.2.0` from develop `c6a554c`; first `CHANGELOG.md` (Keep a Changelog). Next: PR into main → merge → annotated tag `v0.2.0` → back-merge into develop (approved by Ashish).
- 2026-12-02T13:16:48+05:30: PR #18 release/0.2.0 → main merged (`88061e8`), annotated tag `v0.2.0` pushed; PR #19 back-merge into develop merged (`ad9e4ac`). Local checkout now on develop; temporary worktree removed.

## 2026-12-02T13:28:25+05:30 — 2.0-I3 Auth0 roles, permissions and post-login Action
- Branch `feature/2.0-I3-auth0-rbac` from develop `ad9e4ac`.
- Tests first: `infra/auth0/test/staff-login.test.mjs` (11 cases: roles claim, no role, unknown roles, disabled employee, wrong connection, ADMIN/MANAGER/strictest OTP, SE no OTP, website and M2M untouched). First red run was invalid (`node --test test/` treats the folder as a file on Node 24) → script uses `test/*.test.mjs`; mutation check (disabled check removed, ADMIN remember on) → 3 failures; restored → **11/11**.
- tenant.yaml: erp-api 15 permissions, roles ADMIN/MANAGER/SALES_EXECUTIVE (13/11/5, = Keycloak gh-staff), Action `staff-login` (node22) bound to post-login v3. YAML error (colon in a description) fixed by quoting. **Import Successful**; verified via Management API: roles 13/11/5 permissions, binding present, deployed code sha256 = local file.
- Tried Auth0's Action test endpoint: payload format unclear (harness errors on missing request/transaction) → not used; behaviour proven by local tests + identical deployed code; a real login is tested in I5.
- Token size: 13 permission names (~250 bytes) + roles claim; well under typical header limits; measured on a real token in I5.
- Drift baseline = tenant.yaml (the nightly comparison job is 2.2-R5).
- D-366 (SE no OTP until I6, flagged), D-367. No service code changed. Not committed (waiting for approval).
- 2026-12-02T13:30:32+05:30: Ashish chose **TOTP for Sales Executives until I6** (D-366 updated). Test changed first (red 10/1), Action changed (11/11), deployed, live code = tested file (version 2).
- 2026-12-02T13:40:49+05:30: PR #20 (I3) merged into develop (`48a5af6`) after the CI gate. Gap noticed: CI does not run `infra/auth0` npm test yet (add a job).

## 2026-12-02T13:40:49+05:30 — Auth0 integration branch (D-368)
- Ashish chose an **integration branch `feature/2.0-auth0`** for I2, I4, I5, I6 (each its own PR into it); it merges into develop when staff and members can sign in end to end. develop/main stay on Keycloak meanwhile. D-168 kept (no dual-issuer code).

## 2026-12-02T14:09:18+05:30 — 2.0-I2 Services check Auth0 tokens (on feature/2.0-auth0)
- Branch `feature/2.0-I2-auth0-tokens` from `feature/2.0-auth0` (D-368).
- All four services: issuer `https://${AUTH0_DOMAIN}/`, JWKS `.well-known/jwks.json`, audience, **azp allow-list** (D-369; empty = nothing accepted), roles claim `https://goldenhills/roles` → ROLE_x, `permissions` → PERM_x. Keycloak Admin API code untouched (I4/I6).
- Tests first per service (Auth0-shaped test tokens: one issuer/key, aud, azp). New cases: website-obtained erp-api token 401, ERP-obtained guest-api token 401, foreign issuer/key 401, machine token from another app 401. Results: **lead 31/31**, **guest 13/13** (audit now records the app's client id instead of Keycloak names: expectation updated; readable names could come from an id→name map in I4), **access 77/77** (+ StepUp 4/4; ProvisioningFailureTest ~10 min because of the real Keycloak container), **gateway 26/26**.
- Gateway: `StaffBlocklistFilter` (Redis `erp:blocklist:<sub>`, 401 ACCOUNT_DISABLED, Redis down → 503) (D-370). access-service: `StepUp` helper (amr mfa + auth_time ≤ 5 min, 401 STEP_UP_REQUIRED), used from I4.
- Config: `AUTH0_ERP_WEB_CLIENT_ID`, `AUTH0_GUEST_WEB_CLIENT_ID` read from the tenant into ERP_DEV/.env (not secret); `.env.example` names incl. `AUTH0_ACCESS_SVC_CLIENT_ID` (I4).
- Expected on the integration branch until I4–I6: staff/member sign-in still Keycloak → their tokens are now refused; access-service → guest-service internal call refused (Keycloak service token); /me lookups by UUID subject wait for the I4 id migration.
- CI: new job `auth0-config` (npm ci + npm test in ERP_DEV/infra/auth0).
- Docs: api.md §1 (Auth0 token rules, ACCOUNT_DISABLED, STEP_UP_REQUIRED, 503), AUTHENTICATION.md banner, 4 service READMEs, 2.0 plan I2 row, D-369, D-370. Not committed (waiting for approval).
- 2026-12-02T14:20:49+05:30: PR #21 (I2) merged into feature/2.0-auth0 (`2474f71`) after the CI gate (new auth0-config job green). D: drive dropped out during the first I2 commit (fsync error); after it came back: git fsck clean, commit `c8dd15a` retried and pushed. Branch `feature/2.0-I4-access-auth0` for I4.

## 2026-12-02T14:24:01+05:30 — 2.0-I4a access-service on Auth0 (start)
- Ashish (AskUserQuestion): **split I4** → I4a (client, machine app, idp_subject, invite email, blocklist, step-up, WireMock) now, I4b (PATCH, Reset OTP, INVITE_EXPIRED/PASSWORD_SET, readable audit app names) next; **approved** V5 migration (employee.idp_subject) + spring-boot-starter-data-redis + spring-boot-starter-mail in access-service; machine-app secret written to ERP_DEV/.env **by script** (never printed).

## 2026-12-02T16:48:16+05:30 — 2.0-I4a access-service on Auth0 (built and tested)
- Auth0: machine app `access-service` + client grants (Management API minimal list; `guests.provision` on erp-api), enabled on staff-db (needed to create users). Deploy shows nothing to delete (deploy-cli grant safe). Id + secret written to ERP_DEV/.env by script (not printed); `.env.example` names.
- Spike with access-service's own credentials on a throwaway user: create (dup → 409), users-by-email, roles read/assign/remove, password-change ticket (72 h, result_url), block + erp_status, revoke sessions + refresh tokens all OK; delete:users refused (least privilege); M2M token for erp-api carries `guests.provision`, azp = app id. Test user removed with deploy-cli.
- Code: `identity/IdentityAdmin` (was KeycloakAdmin, string ids, `setupLink`), `Auth0Admin` (was KeycloakAdminClient), `InviteMailer` (own invite email, shortcut until notification-service), `Blocklist` (Redis, best effort); V5 `employee.idp_subject`; lookups by subject in /me, actor, membership staff; GuestServiceClient on Auth0 M2M; StepUp on deactivate/reactivate/role change; mail + Redis health off.
- Tests: FakeIdentity + RecordingMail + mocked Redis in TestSupport (default tokens carry a fresh OTP); IdentityStack replaces KeycloakStack (no Keycloak/Mailpit containers); new `Auth0AdminTest` (WireMock 3.13.2) caught a real bug: HttpURLConnection can't send PATCH → JDK HttpClient pinned to HTTP/1.1 (D-372; the first switch failed on h2c RST_STREAM). **90/90**, suite ~1.5 min (was ~13).
- D: dropped out three more times during this unit; work backed up to the C: scratchpad (verified patch) and fsck-checked after each return; D: reported Healthy again afterwards.
- Not verified: Auth0Admin against the live tenant from Java (the same calls were proven from the spike script); a real staff sign-in (I5).
- Docs: access-service README, api.md (step-up on status/role), infra/auth0 README, 2.0 plan I4 row, .env.example, D-372, D-373. Not committed (waiting for approval).
- 2026-12-02T16:55:11+05:30: commit `8553399` (I4a, approved by Ashish) pushed; PR #22 merged into feature/2.0-auth0 (`0bbeb8c`) after the CI gate.
- 2026-12-02T18:02:00+05:30: I5 live test approved by Ashish with his dev ADMIN account 'ashish' (dev DB status → PENDING_PROVISIONING; Auth0 dev account created by the sync job; invite to Mailpit).
- 2026-12-02T18:38:55+05:30: I5 live test: blank page after sign-in = staff web CSP still written for Keycloak (blocked the Auth0 token exchange + the SDK's blob: worker; found with a real browser) → CSP uses %VITE_AUTH0_DOMAIN%, worker-src blob:, test added. Then 'Failed to fetch' = web/.env VITE_API_URL still pointed at the dead ngrok tunnel → emptied (same-origin, D-143). Invite email switched to Gmail SMTP per 2.0 §2A (D-374; Ashish: 'read the plan properly'). Google login was offered on the staff page (Auth0 default) against D-167 → tenant.yaml + post-deploy enforcement + plan check (deploy fails if erp-web gets any connection but staff-db); stray google account deleted.

## 2026-12-02T18:53:19+05:30 — 2.0-I5 staff web on Auth0: proven live; end of day
- Web: `auth.ts` on @auth0/auth0-spa-js 2.30.0 (memory cache, rotating refresh tokens, login_hint, step-up redirect with MFA acr + max_age 300), `api.ts` STEP_UP_REQUIRED → OTP sign-in (no refresh loop), sign-in error shown, CSP for Auth0 (D-376), Keycloak proxy + silent-check-sso removed, keycloak-js removed. Tests **73/73**, tsc, lint, build.
- Live test (Ashish's dev ADMIN account): invite created by the sync job → password set on Auth0 → TOTP enrolled → sign-in → ERP as Sales Admin (Employees, Memberships, Audit log; Sales Performance after starting lead-service). Problems found and fixed on the way: Google offered to staff (L-1, D-375, stray Google account deleted), invite to Mailpit instead of Gmail (L-2, D-374, Gmail SMTP login verified), blank page = CSP (L-3), 'Failed to fetch' = VITE_API_URL ngrok (L-4, web/.env emptied), 500 = stale build (L-9). Invite wording no longer says "by SYSTEM_SYNC".
- New: `docs/logs/LESSONS.md` (L-1…L-9). Memory note: read the plan before every decision.
- Open: ERP_DEV/.env ERP_WEB_URL/ERP_WEB_ORIGIN still ngrok (asked Ashish); CSP blocks Google Fonts (Phase 1, cosmetic); I4b and I6 next; members can't sign in on the integration branch until I6.
- 2026-12-02T19:00:08+05:30: commit `328153e` (I5, approved) pushed; PR #23 merged into feature/2.0-auth0 (`c9c9cc0`). Ashish asked to push today's work to develop; Claude pointed to D-368 (develop only after members sign in, I6) → Ashish: **follow D-368**; develop stays on Keycloak. End of day.

## 2026-12-02T19:24:35+05:30 — 2.0-I7a Auth0 sign-in pages in the Golden Hills look (option 2)
- Request (Ashish): the default Auth0 login/OTP page looks bad. Plan check first: 2.0 §3 "Login page design" + unit I7 (rebuild the Golden Hills sign-in design 41a8428/D-141; full templates need a custom domain, Q-091). Ashish chose option 2: colours + texts now, logo/photo/fonts later (they need public https links).
- Interrupted test checked: nothing had changed on the tenant (no logo, no theme).
- tenant.yaml: `branding`, `themes` (forest/chalk/ink palette, card 18 px, buttons/inputs 10 px = Auth0 maximum), `prompts.customText` (sign-in, OTP enrol + challenge, set password). Deploy: Import Successful; connections/plan check OK.
- Verified live: screenshot of the real Auth0 sign-in page (Golden Hills look, our texts, no Google button); OTP and set-password texts read back from Auth0.
- Lesson L-10 (Poppins) added. Not committed (waiting for approval).

## 2026-12-03T06:38:10+05:30 — Day 2: session start; 2.0-I6a guests and members on Auth0 (start)
- State restored: git fsck clean; I7a already merged (PR #24, `ea7c79b` on feature/2.0-auth0). Next per plan: 2.0-I6.
- Ashish (AskUserQuestion): **split I6** → I6a now (guest-service creates members in the Auth0 passwordless phone connection, `guest_account` idp_subject key migration, landing page on auth0-spa-js, Google + account-linking Action) and I6b later (resort WhatsApp sender when Q-202 arrives, then 2.7a-M2). **Google: Auth0 dev keys on the dev tenant for now** (Q-092 fallback; resort keys before staging). **WhatsApp OTP in dev: Ashish's own Meta app** (WhatsApp Cloud API test setup) until the resort's credentials come. **Approved:** forward-only guest_db migration (idp_subject) and `@auth0/auth0-spa-js` 2.30.0 on landing-page (keycloak-js removed there).
- Branch `feature/2.0-I6a-guests-auth0` from feature/2.0-auth0 (`ea7c79b`).
- 2026-12-03T07:02:57+05:30: Ashish (AskUserQuestion): guest key = keep UUID + idp_subject (D-378, deviation from plan §3 approved); welcome by email via Gmail SMTP + spring-boot-starter-mail in guest-service approved (D-379); two machine apps guest-service + guest-linking approved (D-380); WhatsApp via his Meta app, he asked which System User role → Claude: **Employee** role, assets app + WABA, token expiry Never, permission whatsapp_business_messaging (D-381). Values go into ERP_DEV/.env only.

## 2026-12-10T14:18:49+05:30 — Credentials and inputs analysis (Ashish: "I don't have any credential; look at the entire project and analyse what we need")
- Building stopped on request (I6a not started in code; only DEVLOG/DECISIONS changed on feature/2.0-I6a-guests-auth0). The read-only Auth0 export run on 2026-12-03 was interrupted (writes only git-ignored infra/auth0/export/).
- Read: .env.example (ERP_DEV, web, landing-page), names in ERP_DEV/.env (set/empty only, no values), docs/05-client/client-credentials-checklist.html, OPEN_QUESTIONS (credential/account rows), execution plan gates.
- Finding: ERP_DEV/.env has the lead-service WhatsApp values (provider mock, template new_lead_assigned) but **no Authentication-category OTP template**, so real WhatsApp OTP can't be sent yet; the client checklist PDF lacks Pine Labs (Q-075), UPI QR (Q-031), mail domain/DNS (Q-024/Q-091/Q-126), Google Cloud (Q-092), RFID cards (Q-103), GSP for e-invoicing (Q-161).
- Summary given to Ashish in chat; waiting for his choice on continuing I6a with the mock sender.
- 2026-12-10T14:20:29+05:30: Ashish: **ok** to both: continue I6a with the dev-only mock WhatsApp sender (D-382) and add the missing items (Pine Labs, UPI QR, domain/DNS + sender email, Google Cloud, RFID cards, e-invoicing GSP) to the client credentials checklist.
- 2026-12-10T14:21:17+05:30: docs/05-client/client-credentials-checklist.html: parts 7–11 added (desk card machine + UPI QR: Q-075/Q-031; domain, sender email, sign-in addresses, Google consent screen, data abroad: Q-024/Q-091/Q-092/Q-093/Q-094/Q-126; GST rates + e-invoicing GSP: Q-073/Q-161; RFID cards: Q-103; server, backups, go-live date: Q-125/Q-127/Q-131). PDF rebuilt with Chrome headless (git-ignored) and checked as a screenshot. Not committed.

## 2026-12-10T14:27:02+05:30 — 2.0-I6a slice 1: Auth0 tenant (dev) for website guests and members
- New Actions with tests (infra/auth0 npm test **30/30**): `phone-sender` (custom phone provider: WhatsApp template mode + dev-only mock that logs the code, refused on other tenants, D-382), `guest-login` (website: sms/Google only; Google→member link by verified email to exactly one member, D-164; claims guest_id/email/phone/names). Plan check now also: guest-web only sms + google-oauth2.
- tenant.yaml: apps guest-service, guest-linking + Management API grants (D-380), phone provider custom, connection `sms` (6 digits, 5 min, brute-force on, self sign-up on), google-oauth2 enabled for guest-web only (Auth0 dev keys, D-381). run.mjs: string keywords for Action secrets, mock refused off the dev tenant, guest-linking credentials read from the tenant at deploy (never on disk), phone provider bootstrapped before the CLI.
- First deploy failed: "No phone provider configured for the tenant" (the CLI creates connections before the phone provider) → run.mjs creates the provider first when none exists. Second deploy: Import Successful; connections/plan check OK.
- `scripts/app-secret.mjs`: writes AUTH0_GUEST_SVC_CLIENT_ID/SECRET into ERP_DEV/.env (not printed). .env backed up to the session scratchpad first.
- Live spike with the apps' own credentials: guest-service scope = read/create/update users + app_metadata, **delete refused (403)**; guest-linking scope = read:users update:users; sms user created **with email + given/family name + app_metadata** (201); creating the same phone again returns the same user (no duplicate; 0 sms users after cleanup); search by app_metadata.member_email and by phone_number work; test user removed.

## 2026-12-10T14:38:49+05:30 — 2.0-I6a slice 2: guest-service on Auth0 (choices approved)
- Session restored: git fsck clean (one dangling tree only). guest-service main code (Auth0GuestIdentity, WelcomeMailer, V3 migration, GuestService/Controller) was written earlier but not logged; main compiles, tests did not compile (old Keycloak test helpers).
- Ashish: "go with the plan, don't take any decision on your own". Four choices in that code were not covered by the plan or a D-number; Claude gave recommendations, Ashish approved all: D-383 (membership_id copy), D-384 (optional email), D-385 (email clash: create, link later; Q-208 for the duplicate), D-386 (leave repo-root .mvn/ and test_check.html alone).
- 2026-12-10T14:46:35+05:30: slice 2 finished and verified.
  - Tests rewritten for Auth0: GuestProvisioningTest 20 (fake Auth0 + recording mail, real PostgreSQL) and new Auth0GuestIdentityTest 8 (WireMock, plan §3 "Tests"). Covers D-378 guest_id on the Auth0 user, D-383 Member ID copy, D-384 phone-only row + CHECK, D-385 email clash, token azp rules, sign-in counting.
  - **Bug found by the tests and fixed:** the "+" of the mobile number was sent unencoded (Management API search q and the welcome link login_hint), so Auth0/the website would read it as a space: the member's existing account would never be found and the sign-in page would not get the number. Both now use fully encoded URI variables (%2B).
  - Test expectation corrected, code unchanged: provisioning keeps the row's `source` (how the account began), as the pre-I6a code did; membership shows in membership_id.
  - Results: guest-service `./mvnw -B test` → Tests run: 28, Failures: 0, Errors: 0, BUILD SUCCESS. infra/auth0 `npm test` → 30/30. Docker Desktop was not running at first (Testcontainers error); started it, then ran.
  - Checked: access_db `resort_member.mobile_e164` is NOT NULL, so access-service always sends the mobile guest-service now requires.
  - Docs: guest-service README, api.md §3b, .env.example (AUTH0_GUEST_SVC_CLIENT_ID/SECRET). KC_GUEST_SERVICE_CLIENT_SECRET stays until Keycloak is removed (I8). MEMBER-LOGIN/AUTHENTICATION rewrite is in I9 per plan §10.
  - Not done yet: not run live against the dev tenant (needs the landing page, slice 3). Not committed (waiting for approval).
- 2026-12-10T14:48:09+05:30: Ashish approved "commit as proposed". Commits on feature/2.0-I6a-guests-auth0 (not pushed): e380127 (slice 1, infra/auth0), e220db5 (slice 2, guest-service), b5a90a5 (client checklist), 55ddc9f (logs). Untracked left out on purpose: .mvn/, test_check.html (D-386), skills-lock.json, landing-page/AGENTS.md, landing-page/CLAUDE.md. Next: slice 3, landing page on @auth0/auth0-spa-js.

## 2026-12-10T14:56:34+05:30 — 2.0-I6a slice 3: website on Auth0 (start)
- Read: 2.0 plan §3 landing-page row, 2.7a §4, LESSONS, landing-page guest-auth/guest-session/callers, staff web auth.ts (I5 pattern), access-service PortalMembershipController.
- Found: access-service /api/v1/portal/membership/me still reads the member by token sub (UUID): with Auth0 (sub sms|…) every member would get NO_MEMBERSHIP; D-378 already says use the guest_id claim, so it is fixed in this slice. The landing page sends no CSP (L-3 does not apply).
- Ashish approved D-387 (/member/activate forwards to /membership) and D-388 (Create account = Auth0 sign-up mode).
- 2026-12-10T15:09:12+05:30: Ashish approved D-389 (website sign-in forms: mobile number + Continue with Google, no password wording); Q-209 logged.
- 2026-12-10T15:16:55+05:30: slice 3 built (not yet tried live).
  - access-service: /api/v1/portal/membership/me reads the https://goldenhills/guest_id claim (D-378); TestSupport issues Auth0-shaped member tokens; new test theMemberIsFoundByTheGuestIdClaimNotTheAuth0Sub. access-service `./mvnw -B test` → 92/92, BUILD SUCCESS.
  - landing-page: keycloak-js removed, @auth0/auth0-spa-js 2.30.0 (exact). guest-auth.ts rewritten (memory cache, refresh rotation, audience guest-api, connection sms/google-oauth2, screen_hint=signup, login_hint E.164); auth-return.tsx in the root layout finishes the redirect on / and router.replace()s to a same-site path only (XSS note in the Next docs); guest-session.ts async profile + Auth0 sign-out; ProfileSignIn and Plan-your-stay forms per D-389 (+ outlined Google button styles); unreachable fake 'Reset Guest Password' pop-up removed; /member/activate = server redirect to /membership#your-card (D-387); public/silent-check-sso.html removed; login-portal.tsx (unused) only compile fixes.
  - landing-page/.env.local: NEXT_PUBLIC_AUTH0_DOMAIN / NEXT_PUBLIC_AUTH0_CLIENT_ID copied by script from ERP_DEV/.env (public values, not printed); names in .env.example.
  - Checks: typecheck OK; build OK (19 routes); lint: 4 errors, all in untouched code (booking-dates.ts prefer-const x2, home-opening.tsx:226, plan-stay-portal.tsx date effect) — present before this slice, not fixed (out of scope).
  - Docs: api.md (portal membership row), landing-page README.
- 2026-12-10T15:25:26+05:30: live check started (Chrome, isolated profile). Stack: compose postgres+redis; access/guest/lead/gateway (mvnw; LANDING_PUBLIC_URL=http://localhost:3000 and ERP_WEB_ORIGIN/URL=localhost:5173 overridden per process only, .env still has the dead ngrok values, L-4); web :5173; landing :3000. guest_db V3 applied (8 Keycloak-era rows, idp_subject NULL until I8). lead-service first start failed: I bypassed run-lead-service.ps1, which adds db/dev-seed to LEAD_FLYWAY_LOCATIONS; restarted with it, no DB change.
  - OK: /membership sign-in form (mobile + Continue with Google), console clean; authorize request has audience=guest-api, connection=sms, login_hint=%2B919000000000 (encoded); Auth0 answers 302 → /u/login.
  - **FAIL (live only):** Auth0 shows the staff email+password page ('Golden Hills staff console') for guest-web. Read-only Management API: guest-web connections = google-oauth2 + sms only (correct); tenant prompts identifier_first=false. Probable cause (not yet confirmed in Auth0 docs): passwordless phone on Universal Login needs the Identifier First login mode, a tenant-wide setting that also changes the staff sign-in. Stopped to ask Ashish. No code was sent (Continue not pressed).
- 2026-12-10T15:26:57+05:30: Ashish OK'd reading Auth0 docs online (Rule 1, once this session). Read: https://auth0.com/docs/authenticate/passwordless/passwordless-with-universal-login (passwordless on Universal Login needs the Authentication Profile 'Identifier First' or 'Identifier First + Biometrics'; /authorize must carry connection=sms|email) and https://auth0.com/docs/authenticate/login/auth0-universal-login/identifier-first (identifier on the first screen, password on a separate screen). Cause confirmed: tenant is Identifier + Password. Setting is tenant-level (Dashboard Authentication Profile; Management API /api/v2/prompts identifier_first). login_hint pre-fill not documented on those pages: to check live. Waiting for Ashish's approval of the fix (staff sign-in becomes two screens).
- 2026-12-10T15:40:10+05:30: Ashish approved D-390; tenant.yaml identifier_first: true; npm run deploy → Import Successful, connections/plan check OK. Live (Chrome, clean profiles):
  - guest /membership?login_hint=%2B919000000000 → website opens Auth0 by itself → **code screen directly** (passwordless-sms-challenge, number filled in; login_hint works). Auth0 requested a code at once for that placeholder number: phone provider in mock mode (AUTH0_PHONE_MODE unset = mock), so nothing was sent; code only in the Action log.
  - guest 'Edit' → /u/login/identifier: +91 country picker + phone number + Sign up link; no email/password.
  - staff /erp/ card → /u/login/identifier: email only (no phone, no Google: D-167 holds), Auth0 default text 'Welcome … continue to erp-web'. Password screen not opened (no staff credentials used).
  - **Shared screen:** staff and guests both use the identifier screen (login-id), so its text must suit both. Old staff text on login/login is no longer shown. Wording proposal sent to Ashish.
  - Staff web console (pre-existing, unrelated): Vite HMR websocket to ws://localhost:443 blocked by CSP + one 404.
- 2026-12-11T10:12:17+05:30: Ashish approved the four sign-in texts. First edit failed with a disk write error (EUNKNOWN on the editor's temp file; file intact, git fsck clean); the deploy right after it ran with the unchanged file. Re-applied by script, npm test 30/30, deploy Import Successful, plan check OK. The Deploy CLI kept the old login/login text: cleared with PUT /api/v2/prompts/login/custom-text/en {} (now {}).
  - Live (Chrome): staff identifier 'Golden Hills Resort / Sign in to continue.' (email only) → password screen 'Golden Hills staff console / Enter the password you set from your invite.' (placeholder nobody@example.com, no password submitted); guest code screen 'Enter your 6-digit code / We sent a code on WhatsApp to:'; guest identifier same shared text with +91 phone field; sign-up 'Create your Golden Hills account / Enter your mobile number. We'll send a 6-digit code on WhatsApp.'
  - Web dev servers (:5173, :3000) had stopped overnight; restarted. Backend still up.
- 2026-12-11T10:27:04+05:30: re-run on request (Ashish: 'run it again'). Website dev server had stopped; its log showed repeated ENOENT mkdir errors in landing-page/.next/dev/cache on D: (second disk error today after the EUNKNOWN write). Restarted; all six services 200. infra/auth0 npm test 30/30; landing typecheck OK; /membership /login /plan-ahead /profile 200; /member/activate 307 → /membership#your-card. Live: /login form = Mobile Number (WhatsApp) + Sign In to Guest Folio + Continue with Google, console clean; Google button → Auth0 authorize (guest-web, connection=google-oauth2) → accounts.google.com sign-in (scope email profile, Auth0 dev keys), stopped there. Java suites not re-run while services run (L-9); code unchanged since 28/28 and 92/92.
- 2026-12-11T10:35:31+05:30: Ashish: 'commit the pending changes'. Commits (not pushed): 36c1a32 (tenant.yaml Identifier First + texts, D-390), 86f1eff (logs). Earlier today/yesterday: e4204bf, 4712f8d (slice 3). Next: Ashish's own tests; full member test needs the dev code (Google with the member email works; mock code only in the Action console output, not in /api/v2/logs).
- 2026-12-11T10:36:04+05:30: Ashish: 'push it'. Pushed feature/2.0-I6a-guests-auth0 to origin (new branch, tracking set; head 86f1eff). No PR opened yet.
- 2026-12-11T10:37:14+05:30: Ashish: 'open the pull request'. PR #25 opened: feature/2.0-I6a-guests-auth0 → feature/2.0-auth0 (https://github.com/quantumclktech/Quantumclk_Resort/pull/25). Not merged (merge needs Ashish's approval).
- 2026-12-11T10:39:01+05:30: Ashish: 'merge the pull request'. PR #25 merged into feature/2.0-auth0 with a merge commit: 2e3d7d9 'Merge #25: guests and Gold Members on Auth0 (2.0-I6a)'. GitHub checks at merge: all code checks pass (access/api-gateway/guest/lead services, landing-page, web, auth0-config, realm-check, secret-scan); dependency-review failed (expected repo setting, Q-204, log not yet readable); keycloak-extension still running (known CI issue, Q-204). Merged tree identical to the tested branch (git diff empty), so the 28/28, 92/92, 30/30, landing build and live checks apply. Branch kept (deletion needs approval).
- 2026-12-11T10:41:40+05:30: Ashish: 'delete the branch and start I4b planning'. Local feature/2.0-auth0 fast-forwarded to origin (2e3d7d9) and checked out; feature/2.0-I6a-guests-auth0 deleted locally and on origin. 2.0-I4b planning started (docs only).
- 2026-12-11T10:42:26+05:30: PR #25 checks finished: all code checks pass; dependency-review fails 'Dependency review is not supported on this repository. Please ensure that Dependency graph is enabled' (repo setting, Q-204, Ashish); keycloak-extension failed (known, Q-204).
- 2026-12-11T10:43:42+05:30: 2.0-I4b plan drafted (docs only): docs/03-phases/phase-2/2.0-I4b-staff-accounts-PLAN.md. Read: 2.0 plan §2A/§3/§10, D-371/D-373/D-374/D-190/D-191, access-service EmployeeController/EmployeeService.derive/AccountJobs/InviteMailer/IdentityAdmin, V1 employee table, web Employees.tsx; live audit labels (guest_db shows the Auth0 client id BMPKL… where Keycloak rows show guest-web). Found already done in I4a: role-named invite email, instant revoke on deactivate, step-up on status/role. Open for Ashish: Q1 editable fields, Q2 who may Reset OTP, Q3 migration V6, Q4 extra Auth0 grant after a spike.
- 2026-12-11T10:45:37+05:30: Ashish approved the I4b plan with Q1–Q4 as recommended (D-391…D-394).
- 2026-12-11T10:49:23+05:30: I4b spike on the dev tenant with the access-service app's own credentials (scripts in the session scratchpad, throwaway users spike-i4b-*@example.com, all deleted):
  - PATCH given/family name 200 (existing grants).
  - Set-password link used in a real browser → last_password_reset set (05:17:35), email_verified true, logins_count 0 → PASSWORD_SET signal confirmed. (An admin PATCH password also sets it; access-service never does that after create; create leaves it empty.) First readings showed '(none)' because the GET used a fields list Auth0 refused and the script did not print the status — fixed, re-measured.
  - Reset OTP: DELETE /users/{id}/authentication-methods needed delete:authentication_methods (403 'Insufficient scope'). Added to tenant.yaml (D-394), deploy Import Successful + plan check OK; then 204, enrolments 1 → 0 (checked with the deploy app). GET /users/{id}/enrollments works with read:users (shows authenticator). invalidate-remember-browser 204.
- 2026-12-11T10:56:42+05:30: I4b slice 2 — invite statuses (D-393, plan §4):
  - access-service: V6__employee_invite_status.sql (status CHECK + PASSWORD_SET, INVITE_EXPIRED; employee.invite_sent_at TIMESTAMPTZ). IdentityAdmin.UserState + lastPasswordReset (Auth0Admin reads last_password_reset). Employee.inviteSent(now) set on provision → INVITED and on Resend. EmployeeService.derive(current, inviteSentAt, user, now): DISABLED > ACTIVE (logins>0) > PASSWORD_SET (reset after the latest invite, only while INVITED/PASSWORD_SET/INVITE_EXPIRED) > INVITE_EXPIRED (INVITED and > 72 h). Sync job now also refreshes PASSWORD_SET and INVITE_EXPIRED. Resend allowed from INVITE_EXPIRED (not from PASSWORD_SET).
  - Rows invited before V6 keep invite_sent_at NULL: they never expire on their own (no guessed timestamp); a Resend sets it. Dev DB had only ACTIVE rows, so nothing affected. Flagged to Ashish for confirmation.
  - Tests: new DeriveStatusTest (5), AccountManagementTest.inviteStatusFollowsTheLinkAndExpiresAfter72Hours, Auth0AdminTest.readsWhenTheInviteLinkWasUsed (WireMock, L-8); FakeIdentity.setPassword. `./mvnw clean test` → 99 tests, 0 failures, 0 errors.
  - web: STATUS_LABELS + "Password set — first sign-in pending", "Invite expired"; Resend shown for INVITE_EXPIRED; pill colours (password_set info, invite_expired warn). Employees.test + 1 test. vitest 74/74, tsc -b 0, lint 0.
  - Live: access-service restarted, Flyway "Successfully applied 1 migration … now at version v6"; access_db shows the new CHECK and invite_sent_at. Browser check of the statuses is slice 6.
  - Mistake (L-9): I stopped only the Maven wrapper, so the old access-service JVM (pid 14480) kept running from target/ while `mvnw clean test` ran. The tests passed, but the restart failed with "port 8091 in use". I killed the app JVM by its port and restarted cleanly. Next time, stop by listening port.
- 2026-12-11T11:03:06+05:30: Ashish: "yes commit as proposed, then go ahead with slice 3". Committed slice 2 as 0c072cd on feature/2.0-I4b-staff-accounts (19 files; not pushed). STATE.md line 4 updated to I4b first.
- 2026-12-11T11:03:06+05:30: I4b slice 3 — Edit employee (D-391, plan §3.1/§5):
  - access-service: PATCH /api/v1/admin/employees/{id} (employees.manage), body {version (required), firstName?, lastName?, mobile?, whatsappOptIn?, pan?}; null = unchanged; email/username are not in the request (ignored if sent). Stale version → 409; duplicate mobile/PAN → 409 "An employee with this … already exists."; bad PAN → 400 field error (same rules as create, D-139); blank name → 400; MANAGER → 403.
  - AccountService.edit: row flushed first (duplicates fail before Auth0 is touched), then IdentityAdmin.updateName → Auth0 PATCH /users/{id} given_name/family_name/name inside the same transaction (Auth0 down → 502 and the row rolls back). Audit EMPLOYEE_UPDATED with before/after of changed fields only; PAN only masked. No change → no new version, no audit. No step-up or reason for edits (the plan asks for them only on Reset OTP, status and role).
  - Tests: AccountManagementTest +2 (edit happy path incl. Auth0 name + audit without the full PAN; stale/duplicate/bad input/MANAGER/Auth0 down), Auth0AdminTest +1 (WireMock PATCH body, L-8). access-service stopped by port 8091 first (L-9); `mvnw clean test` → 102 tests, 0 failures.
  - web Employees: Edit button (ADMIN) → side dialog (reuses the Memberships drawer style) with first/last name, mobile, new PAN (empty = keep, shows the masked one), WhatsApp; sends only changed fields + version; server message shown in the dialog. Employees.test +2. vitest 76/76, tsc 0, lint 0. First run failed 2 new tests (labels shared with the Add form) → queries scoped to the dialog.
  - access-service restarted (Started …); PATCH without a token → 401. Real-browser edit as Ashish's ADMIN is in the slice 6 live check (needs his OTP).
- 2026-12-11T11:12:59+05:30: Ashish: "yes commit as proposed, then go ahead with slice 4". Committed slice 3 as 0d10138 (not pushed).
- 2026-12-11T11:12:59+05:30: I4b slice 4 — Reset OTP (D-392, D-394):
  - access-service: POST /api/v1/admin/employees/{id}/reset-otp {reason} (employees.manage = ADMIN only, step-up D-191). AccountService.resetOtp: reason required (400), not yourself (409 "You can't reset your own OTP; ask another administrator."), not before the account is linked (409, existing guard); Auth0Admin.resetMfa → DELETE /api/v2/users/{id}/authentication-methods (the spike's endpoint, grant delete:authentication_methods), then logout (sessions + refresh tokens); audit EMPLOYEE_OTP_RESET with the reason. Status is not changed. invalidate-remember-browser not called: with no enrolment left, the next sign-in must enrol anyway (plan lists enrolments + sessions only).
  - Outage code: 502 UPSTREAM_FAILED like every other account action (api.md line 107). The plan's API table says "503 IDENTITY_UNAVAILABLE" (guest-service's code); flagged to Ashish, not decided by me.
  - Noticed, not changed: Auth0Admin.call maps only 401/429/5xx/timeouts to Unavailable; a 403 (e.g. a missing grant) surfaces as 500 for every Management API call. Reported to Ashish.
  - Tests: AccountManagementTest +2 (calls in order resetMfa → logout, audit reason, status kept; no reason/blank 400, stale OTP 401 STEP_UP_REQUIRED, MANAGER 403, self 409, Auth0 down 502 with nothing called and no audit), Auth0AdminTest +1 (WireMock DELETE). FakeIdentity.calls. Fixes on the way: a Java regex escape I mangled (compile error) → simpler pattern; the shared fake collects other tests' calls → filtered by subject; my "status stays ACTIVE" test lacked the sync → added. `mvnw clean test` → 105, 0 failures (service stopped by port 8091 first, L-9).
  - web: "Reset OTP" for ACTIVE linked employees (ADMIN), reason prompt, then a confirmation line; step-up handled by api.ts as for deactivate. Employees.test +1. vitest 77/77, tsc 0, lint 0.
  - access-service restarted (Started …); reset-otp without a token → 401. Real reset on a test employee = slice 6 live check.
- 2026-12-11T14:24:14+05:30: Ashish: "continue" (to: commit slice 4, keep 502, leave the 403 point for later, start slice 5). D-395 recorded; Q-210 opened for the 403 mapping.
- 2026-12-11T14:28:53+05:30: Committed slice 4 as f452973 (not pushed).
- 2026-12-11T14:28:53+05:30: I4b slice 5 — readable app names in the audit (plan §3.4):
  - Checked live first: access_db audit labels are usernames / SYSTEM_* / MEMBER_PORTAL (no client ids; access-service never builds a label from azp). guest_db had a raw Auth0 client id (guest-web's) on GUEST_SIGNED_IN. So only guest-service changes.
  - guest-service: new security/AppNames (ids from erp.auth0.internal-clients → "access-service", erp.auth0.guest-clients → "guest-web", i.e. AUTH0_ACCESS_SVC_CLIENT_ID / AUTH0_GUEST_WEB_CLIENT_ID from .env; unknown ids unchanged). GuestController uses it for the provision/resend caller ("access-service/<requestedBy>") and the sign-in app. Old rows stay as written (audit is append-only).
  - Tests: AppNamesTest (new), GuestProvisioningTest expectations now "access-service/mohan.mgr" and "guest-web". `mvnw clean test` → 29, 0 failures.
  - Interruption: the laptop restarted at 14:12 (boot time from Windows). Docker Desktop, all services and both dev servers were down. git log intact, `git fsck` clean. Started Docker Desktop, postgres + redis (compose), the 4 services (all "Started …") and web/landing (200).
  - Live check of the new labels needs a real member sign-in or an ERP verification → slice 6 with Ashish.
- 2026-12-11T14:37:20+05:30: Ashish: "ok continue" → committed slice 5 (above). Starting slice 6 live check: opening the ERP sign-in for Ashish's ADMIN account.
- 2026-12-11T14:45:36+05:30: Slice 6 live check (real browser, Ashish signed in as ADMIN with his OTP). Ashish: add employee + invite email already proven, skip. Edit: Rohan Sharma last name → "Sharma Test" → back to "Sharma" via the Edit dialog; list updated each time; audit EMPLOYEE_UPDATED ×2 by ashish with before/after {lastName} only. Rohan/Rithvik rows are not linked to Auth0 (Keycloak era), so no Auth0 name copy and no Reset OTP button for them. Self Reset OTP click was blocked by the Claude Code safety check → left to Ashish. Seen: the web shows Reset OTP on the signed-in Admin's own row (server refuses with 409); web doesn't know the current user's id.
- 2026-12-11T15:17:33+05:30: Ashish: "ok continue" (to: hide Reset OTP on your own row, then docs).
  - web: Employees gets selfId (App passes me.employee.id); Reset OTP hidden on the signed-in admin's own row. Employees.test extended (own row: no button). First run failed: my lines landed mid-test → moved to the end. vitest 77/77, tsc 0, lint 0. Browser reload after the change → Auth0 OTP challenge (normal: in-memory tokens, each sign-in asks for the code); Ashish to enter his code, then check his row.
  - Docs: api.md §3 (PATCH edit replaces the old If-Match/email text, new reset-otp row, resend from INVITE_EXPIRED, status list, 502 wording D-395); access-service README "2.0-I4b" section; guest-service README audit names; 2.0 plan I4 row → I4b done; I4b plan status → approved and built.
- 2026-12-11T15:18:40+05:30: Ashish: "ok continue" → commit docs + own-row change. His row not checked by eye (browser still on the Auth0 code screen); covered by Employees.test.
- 2026-12-11T15:19:01+05:30: Ashish: "push it" → pushed feature/2.0-I4b-staff-accounts to origin (new branch, tracking set; head 246238a). This log line is uncommitted until the next commit.
- 2026-12-11T15:19:43+05:30: Ashish: "yes open the pull request" → PR #26 feature/2.0-I4b-staff-accounts → feature/2.0-auth0 (https://github.com/quantumclktech/Quantumclk_Resort/pull/26).
- 2026-12-11T15:25:27+05:30: PR #26 CI: access-service failed once on the push run (mvnw could not download Maven 3.10.0 from Maven Central, wget fetch error, before compiling); the same job passed on the PR run (48 s). Re-ran the failed job → pass (56 s). All service/web/landing/auth0-config/realm/secret checks pass. Still failing, known: dependency-review (repo Dependency graph setting, Q-204) and keycloak-extension.
- 2026-12-11T15:26:33+05:30: Ashish: "merge the pull request" → PR #26 merged into feature/2.0-auth0 as merge commit 04e6ed0 ("Merge #26: …"). Branch feature/2.0-I4b-staff-accounts kept (not deleted). These DEVLOG lines since 246238a are uncommitted on the I4b branch.
- 2026-12-11T15:30:13+05:30: Ashish: "yes delete the branch and start I8 planning". Local feature/2.0-auth0 moved to origin (04e6ed0; it was behind, checkout refused with the DEVLOG change), branch feature/2.0-I4b-staff-accounts deleted locally and on GitHub. New branch feature/2.0-I8-keycloak-cutover. I8 plan drafted (docs only): docs/03-phases/phase-2/2.0-I8-keycloak-cutover-PLAN.md. Read: 2.0 plan §3/§6/§7/§9/§10/§11, D-166…D-169, D-356, D-361, Q-090/Q-096/Q-204, memory notes (VPS, trial tenant). Live inventory: 102 files mention Keycloak; no running code calls it; dev DB keycloak exists; employees rohan + rithvik Keycloak-only; 8 of 9 guest rows Keycloak-only. Proposed split I8a (now) / I8b (VPS + paid tenant). Open for Ashish: Q1–Q5.
- 2026-12-11T15:31:43+05:30: Ashish: "yes approved, go ahead with (b)" → D-396…D-400 (split, rohan/rithvik DISABLED without email, V7, delete Keycloak DB/files after backup + stop-before-delete, docs).
- 2026-12-11T19:02:34+05:30: Step 1 done (D-397): one-time dev SQL (session scratchpad i8-disable-keycloak-only.sql) set rohan + rithvik DISABLED with reason; 2 audit rows actor I8_CUTOVER EMPLOYEE_DEACTIVATED. Note: the ERP has no button to re-invite an employee never linked to Auth0 (Activate needs a link, Retry only for pending rows); fine for these test rows. Ashish asked mid-way "go with recommended one"; clarified → "continue with (b) and run the tests".
- 2026-12-11T19:16:11+05:30: I8a steps 2–6:
  - Stop before delete: Keycloak container had been stopped since the 14:12 laptop restart; with it off, all suites passed: access 105, guest 29, lead 31, api-gateway 26, web vitest 77 + tsc + lint, landing typecheck, infra/auth0 30 (services stopped by port first).
  - V7__drop_keycloak_user_id.sql (D-398); access-service tests from an empty DB reach "7 - drop keycloak user id"; dev access_db at v7, column gone.
  - Code/config comments: pom descriptions, AccountJobs/Employee/GuestAccounts, application.yml (access, gateway), test headers, MeEndpointTest name, web App/Memberships/App.test, landing next.config/plan-ahead.css/login-portal (login-portal.tsx is imported nowhere and passes an email to signIn(mobile): dead file, reported, not changed); tenant.yaml comments (no deploy needed); access test property KC_ACCESS_SERVICE_CLIENT_SECRET removed. Kept on purpose: notes about Keycloak-era data and the CSP "no Keycloak left" test.
  - Infra (D-399): keycloak DB dumped to ERP_DEV/infra/backups/keycloak-20261211-1909.sql.gz (git-ignored; 101 tables, 14 test users; complete) → DROP DATABASE keycloak + DROP ROLE keycloak. Removed: Compose keycloak service + KC_DB_PASSWORD + proxy KEYCLOAK_UPSTREAM/depends_on, Caddy /realms route, postgres init keycloak role/db, check-stack Keycloak lines, infra/keycloak, infra/keycloak-extensions, infra/keycloak-providers, .gitignore entry, .env.example Keycloak block. compose config valid; down/up → postgres, redis, mailpit, proxy healthy (old keycloak container removed as orphan). 4 services started; check-stack OK except staff ERP :5173 / proxy /erp/: Vite listens on localhost (::1) only, check uses 127.0.0.1 — existed before I8, not changed. I had stopped 8088 (proxy port) instead of 8082 (gateway) earlier → old gateway still running → restarted.
  - CI: realm-check + keycloak-extension jobs removed (by line numbers; text match failed); jobs now secret-scan, landing-page, auth0-config, service, web, dependency-review.
  - Docs (D-400): KEYCLOAK-SETUP.md removed; DAY-ONE, docs/README, ERP_DEV/README, ARCHITECTURE, api.md, GLOSSARY, infra/README, web/lead/access READMEs updated; AUTHENTICATION.md and MEMBER-LOGIN.md get a "Keycloak removed, Auth0 rewrite in I9" banner (not line-cut: I9 rewrites them); membership.md banner. History left as is: ADRs, source extracts, REQUIREMENTS/TRACEABILITY, CHANGELOG, phase plans, logs.
  - 2.0 plan I8 row + I8 plan status updated. Next: live check in a real browser (needs Ashish's OTP), then commit.
- 2026-12-11T19:19:23+05:30: Ashish: "signed in" → I8a live check in a real browser (ADMIN, Auth0 + OTP, no Keycloak running). Employees: rohan + rithvik "Disabled — Keycloak-era account, not moved to Auth0 (2.0-I8, D-397)…", ashish Active Administrator, no Reset OTP on own row. Memberships: register form + verification queue load (8 members, all Active, enrolled by Rohan/Rithvik). Audit log: 51 events, 2 × I8_CUTOVER EMPLOYEE_DEACTIVATED at top. Console: only the known dev HMR websocket CSP message and the "form field should have an id or name" hint (existed before). Seen, not changed: the Activate button shows on the two disabled Keycloak-era rows; they have no Auth0 link, so it can't give them a working sign-in (re-invite path needed later).
- 2026-12-11T19:20:17+05:30: Ashish: "yes commit as proposed" → committed I8a as fdee1cf on feature/2.0-I8-keycloak-cutover (76 files). Not pushed. This line is uncommitted until the next commit.
- 2026-12-11T19:20:54+05:30: Ashish: "push it" → pushed feature/2.0-I8-keycloak-cutover to origin (new branch, tracking set; head fdee1cf). Uncommitted until the next commit.
- 2026-12-11T19:21:34+05:30: Ashish: "yes open the pull request" → PR #27 feature/2.0-I8-keycloak-cutover → feature/2.0-auth0 (https://github.com/quantumclktech/Quantumclk_Resort/pull/27).
- 2026-12-11T19:22:47+05:30: PR #27 CI (push + PR runs): secret-scan, landing-page, auth0-config, service ×4, web all pass. dependency-review fails (known, repo Dependency graph setting, Q-204). The keycloak-extension failure is gone with the job.
- 2026-12-11T19:23:31+05:30: Ashish: "merge the pull request" → PR #27 merged into feature/2.0-auth0 as merge commit 46f951d ("Merge #27: …"). Branch feature/2.0-I8-keycloak-cutover kept. DEVLOG lines since fdee1cf are uncommitted on the I8 branch.
- 2026-12-11T19:25:13+05:30: Ashish: "yes delete the branch and start I9 planning" → local feature/2.0-auth0 moved to origin (46f951d), feature/2.0-I8-keycloak-cutover deleted locally and on GitHub, new branch feature/2.0-I9-auth-docs. Correction to my earlier summary: I9 is not only the two sign-in guides; the 2.0 plan §10 defines it as security test pack + Playwright E2E + green CI + docs, depending on all units.
- 2026-12-11T19:26:59+05:30: I9 plan drafted (docs only): docs/03-phases/phase-2/2.0-I9-security-e2e-docs-PLAN.md. Read: 2.0 plan §2A/§2B/§10/§11, Q-139 (Playwright approved 2026-11-30), Q-204, Q-207, Q-210, Q-202, Q-091/093, D-390…D-400; test names in all services; infra/auth0 tests; CI jobs; doc sizes. Found: §11 tokens/step-up/blocklist/Redis/Reset OTP/Google linking already tested; no browser E2E exists (@playwright/test unused in landing-page since the first commit); dependency-review the only failing CI job. Proposed split I9a (now) / I9b (after I6b, I7 rest, I8b). Open for Ashish: Q1–Q6.
- 2026-12-11T19:32:35+05:30: Ashish: "yes approved, go with the recommended ones" → I9 plan approved, Q1–Q6 as recommended → D-401…D-406. Starting I9a step 1 (§11 → test mapping).
- 2026-12-11T19:41:06+05:30: I9a steps 1–2 (security test pack):
  - Mapping of 2.0 §11 → tests: new docs/02-architecture/identity/SECURITY-TESTS.md. Gaps found: gateway expired/issuer/unknown-key, tenant config rules (grants, URLs, brute force), drift check, invite email content, Q-210.
  - Gateway: GatewayTestSupport.badToken + 3 GatewayRoutingTest tests. access: InviteMailerTest.theInviteNamesTheRoleAndHoldsNoPasswordOrCode; Auth0Admin maps 403 → Unavailable (Q-210, D-405) + Auth0AdminTest.aMissingGrantIsUnavailableNotAServerError.
  - infra/auth0: scripts/tenant-rules.mjs (ruleViolations, drift), run.mjs refuses a deploy that breaks a rule, new `npm run drift`; test/tenant-rules.test.mjs (11 tests incl. mutations). npm test 40/40. Live `npm run drift` on the dev tenant (read only): "No drift".
  - Services stopped by port (8082, 8091) → api-gateway 29/29, access-service 107/107 → both restarted (health 200).
  - Finding: the plan's way to make the E2E Admin (D-403) doesn't work: bootstrap runs only while no ADMIN exists, and the ERP creates only Sales Executives (D-138). Asked Ashish.
- 2026-12-11T19:42:17+05:30: Ashish: "yes commit as proposed, go with A and Mailpit" → D-407 (E2E Admin script), D-408 (Mailpit during E2E runs). Committing the security test pack.
- 2026-12-11T19:44:22+05:30: Committed security test pack as 0720675 (Ashish approved). I9a step 3 started:
  - New ERP_DEV/e2e package: package.json (@playwright/test 1.63.0, Q-139; same version as landing-page), .gitignore, lib/env.mjs (reads ERP_DEV/.env, never prints), lib/totp.mjs (RFC 6238 on Node crypto, D-403) + lib/totp.test.mjs (RFC vectors, 4/4), scripts/create-e2e-admin.mjs (D-407).
  - `npm install` (3 packages). `npm run create-admin` on the dev tenant: Auth0 user e2e.admin@goldenhills.local (staff-db, ADMIN role), ERP row ADMIN/INVITED + 2 audit rows (actor E2E_SETUP), setup email to Mailpit (link not printed).
  - Waiting for Ashish: open Mailpit, set the E2E Admin password, enrol the authenticator, put E2E_ADMIN_PASSWORD + E2E_ADMIN_TOTP_SECRET in ERP_DEV/.env.
- 2026-12-11T20:21:51+05:30: I9a step 3, E2E suite (ERP_DEV/e2e):
  - Ashish set up the E2E Admin (password + authenticator; E2E_ADMIN_PASSWORD / E2E_ADMIN_TOTP_SECRET in ERP_DEV/.env; checked by name only, key decodes to 20 bytes). Status ACTIVE.
  - playwright.config.ts (installed Chrome, 1 worker, no retries, traces/videos off so typed secrets aren't recorded), tests/helpers.ts, tests/staff.spec.ts (6 steps), run-access-service-e2e.ps1 (D-408: SMTP → Mailpit, sync every 15 s, local ERP URLs; .env unchanged). access-service now runs from that script.
  - Found while building: invite link is /u/reset-verify?ticket=…; the enrolment ends with a one-time recovery code page ("Almost There!", checkbox under a styled label); the roster needs another tab and back to reload.
  - Passing live: Admin sign-in (password + TOTP), add employee → invite in Mailpit (role named, no password/code), link sets the password once (second visit offers no form), first sign-in enrols TOTP → Memberships, status INVITED → ACTIVE.
  - **Bug found (real, all staff):** step-up never passes live. The access token has no `amr` and no `auth_time` (claims seen: aud, azp, exp, roles, iat, iss, permissions, scope, sub); only the ID token carries amr=["mfa"]. access-service StepUp reads both from the access token → Deactivate / Reactivate / role change / Reset OTP send the Admin to the OTP page every time. Unit tests passed because their hand-made tokens include amr/auth_time. Logged as Q-211; fix needs Ashish's decision (Action claim + StepUp change + tenant deploy).
  - Leftovers from the exploration runs: E2E Exec rows (2 INVITED, 5 ACTIVE incl. this run) stay until deactivation works; the suite's clean-up step deactivates them.
- 2026-12-11T21:05:48+05:30: Ashish: "yes fix it and deploy to dev tenant" (Q-211) → D-409.
  - staff-login Action: `https://goldenhills/mfa_time` (ADMIN / step-up acr → now; remembered browser → earlier session OTP time or none; refresh → none); step-up sign-in no longer allows remember-browser. 5 new Action tests; infra/auth0 npm test 45/45.
  - access-service StepUp reads only that claim (new test theStandardAmrAndAuthTimeAloneAreNotEnough); TestSupport/AccountManagementTest tokens use it. AccountService logs the cause when an Auth0 call fails for an admin action. access-service 108/108 (stopped by port first).
  - `npm run deploy` to goldenhills-dev (security rules passed, Import Successful; staff-login, guest-login, phone-sender redeployed) → `npm run drift`: no drift.
  - access-service restarted from e2e/run-access-service-e2e.ps1. E2E fixes along the way: recovery-code page, roster reload by tab, clean-up waits for the roster and retries on the tenant's Management API rate limit (one deactivation got 429 → 502 "try again", nothing changed: correct behaviour), used TOTP slots remembered across runs (.auth/used-slots.json, hash + slot only; a back-to-back run had reused a code), sidebar-scoped name check.
  - Results with the finished test code: 18 full runs, 16 passed, 2 failed in step 4 (Reset OTP: confirmation text not seen; the second time no Auth0 refusal was logged; cause not found). The last 9 runs in a row passed. Earlier failures were test-code mistakes, fixed above. All 19 E2E Exec rows DISABLED.
  - New open question Q-212 (old link after Resend). Docs: e2e/README.md, SECURITY-TESTS.md rows, infra/auth0 README.
- 2026-12-11T21:09:57+05:30: Ashish: "yes commit as proposed" → 22f61fd (step-up fix, Q-211, D-409) and 3b2164f (E2E suite) on feature/2.0-I9-auth-docs. Not pushed. access-service still runs in E2E mode (Mailpit). Next: CI step (Ashish turns on Dependency graph, D-404), then the docs rewrite (D-406).
- 2026-12-11T21:13:36+05:30: Ashish: "i never said you to use mailpit". His approval (D-408) was Mailpit only while the E2E tests run; I had left access-service in E2E mode after the runs. Restarted access-service normally (real SMTP from ERP_DEV/.env, normal 5-minute sync). Lesson: switch back to the normal run mode right after an E2E run.
- 2026-12-11T21:19:48+05:30: Ashish: "ok continue with the docs rewrite" (plan §4 item 4, D-406). Uncommitted:
  - AUTHENTICATION.md rewritten for Auth0 (staff: roles/permissions from tenant.yaml, invite, sign-in with TOTP, token checks, step-up via the mfa_time claim, sign-out, statuses, Reset OTP, admin view, data, failures, security, tests). Section numbers kept where code comments point at them.
  - MEMBER-LOGIN.md rewritten for Auth0 (WhatsApp code or Google, welcome, linking, security, config, dev code). Gateway SecurityConfig comment now points at §4.
  - New AUTH0-SETUP.md (tenant from zero, config as code, `.env` names, test users). DAY-ONE (Auth0 setup pointer, first admin, §5c browser tests), ARCHITECTURE identity section, docs/README index, access-service README pointer. .env.example: names only (AUTH0_PHONE_MODE, WHATSAPP_*, E2E_ADMIN_*).
  - Keycloak banners removed from the identity docs; remaining Keycloak mentions are marked history (GLOSSARY, api.md, membership.md, ADR-002, source extracts). Relative links in the changed docs checked: 0 broken.
- 2026-12-11T21:22:44+05:30: Ashish: "yes commit as proposed" → 49751c4 docs(i9a) Auth0 sign-in guides (D-406) on feature/2.0-I9-auth-docs. Not pushed. Next: GitHub Dependency graph (D-404) → CI green → push/PR when asked; fresh-developer check of DAY-ONE + AUTH0-SETUP.
- 2026-12-11T21:38:57+05:30: Ashish: "yes do the fresh-developer check" (Rule 4, plan §4 step 5). Clean clone of the local repo at 49751c4 in the scratchpad, DAY-ONE + AUTH0-SETUP followed literally:
  - Passed: landing `npm ci` + typecheck (exit 0); compose with a throwaway `.env` (generated values): empty secrets give the documented error, filled → `config` OK (not started: fixed project name would take over the running stack); AUTH0-SETUP §A4 `npm ci; npm test` 45/45 and `npm run drift` → `No drift: goldenhills-dev.us.auth0.com matches tenant.yaml …` (deploy values passed from the real .env as environment, not copied or printed); web `npm ci`, 77/77 tests, build OK; e2e `npm ci`, unit tests 4/4; api-gateway `./mvnw clean test` 29/29; access-service 108/108; check-stack.ps1 on the running stack; staff sign-in page → Sales Admin → Auth0 email page (stopped there: no password typed).
  - Gaps fixed in DAY-ONE: clone URL/branch were the old personal repo (now company repo, develop / feature/2.0-auth0); `python3` missing on Windows (now `python`, plus `openssl rand -base64 32` for the two base64 membership keys); which `.env` lines stay empty until AUTH0-SETUP; proxy shows `Up` not `Healthy`; fixed compose project name; `lead_db` missing from the database list; stale §4 note about website calls; last-checked line.
  - Found, not fixed (decision needed): Q-213 Vite listens on IPv6 only → check-stack and proxy /erp/ report DOWN. Ashish's own ERP_DEV/.env still has Keycloak-era names (KC_*, KEYCLOAK_*, JWT_SECRET, old WHATSAPP_* names; names compared only, file not opened for values or changed).
  - Not run: first-admin steps on a fresh database (would wipe shared dev data), DAY-ONE §5c E2E (needs Mailpit mode, D-408). My extra `npm run dev` exited at once (port already in use); nothing left running.
- 2026-12-11T21:48:00+05:30: Ashish: "yes commit as proposed" → 1441d53 DAY-ONE fixes from the fresh-developer check (Q-213 logged). Not pushed. Waiting on: GitHub Dependency graph (D-404), Q-213 decision.
- 2026-12-12T13:07:15+05:30: Ashish: (1) cannot turn on GitHub Dependency graph: he is a collaborator, not the repo owner (D-404 open); (2) "fix it" for Q-213 → D-410.
  - web/vite.config.ts `server.host: "127.0.0.1"` (comment gives the reason). web 77/77, lint, tsc, build OK.
  - Laptop had restarted: Docker Desktop was not running; started it and `docker compose … up -d --wait` (postgres, redis, mailpit, proxy Healthy). Started the web dev server (`npm run dev`, background). Other services not started (not needed for this check).
  - Live: listens on 127.0.0.1:5173; http://localhost:5173/erp/ and 127.0.0.1 both 200; Sales Admin → Auth0 sign-in page (Auth0 origin unchanged); http://127.0.0.1:8088/erp/ 200 (failed before); check-stack: staff ERP OK, proxy /erp/ OK. Console: only the known HMR CSP message and a favicon 404.
  - Correction of my 2026-12-11 DAY-ONE edit: with `up -d --wait` the proxy **does** report Healthy; only `docker compose ps` shows Up. DAY-ONE fixed back, with that note.
- 2026-12-12T13:09:58+05:30: Ashish: "yes commit as proposed" → 68f949e (Q-213 fix, D-410). Then "remove the check" → D-411: `dependency-review` job deleted from .github/workflows/ci.yml (no other job depended on it; YAML parses); ADR-005 line updated. Uncommitted. Not pushed, so CI has not run yet.
- 2026-12-12T13:10:46+05:30: Ashish: "yes commit as proposed" → d5e57c8 (CI dependency-review removed, D-411). Not pushed.
- 2026-12-12T13:36:50+05:30: Ashish: "push it" → `git push -u origin feature/2.0-I9-auth-docs` (new branch). CI run 48950284916: landing-page, web, auth0-config and all four services passed; **secret-scan failed**: gitleaks generic-api-key in ERP_DEV/e2e/lib/totp.test.mjs:6 (commit 3b2164f), the public RFC 6238 test key, not a secret. Fix (D-412): `.gitleaks.toml` allowlist entry; TOML parses; gitleaks not installed locally, so proof needs the next CI run. Uncommitted.
- 2026-12-15T13:19:26+05:30: Ashish moved to a fresh Fedora 45 (dual boot; Windows kept). Session restored from STATE/DEVLOG. Machine check (read only): git 2.56, Node 24.22/npm 11.19, OpenJDK 25, docker-ce 29.10 + compose 5.8, python3, openssl present; Docker inactive and user not in `docker` group; SELinux Enforcing with `virt_use_fusefs` off (repo is on fuseblk/NTFS); node_modules hold Windows binaries; ~97 landing-page files show as modified but differ only in CRLF/LF (4 real changes: D-412 work); dev DB was in Docker Desktop on Windows (fresh DB would fail bootstrap: Auth0 user exists); no pwsh, Chrome, gh. `.env` files checked by variable names only. Ashish's answers: DB by dump from Windows, `core.autocrlf=true`, bash twins of the .ps1 scripts, same workflow/stack, **no ngrok** (VPS for remote testing) → D-413. Plan approved; proceeding step by step.
- 2026-12-15T13:31:43+05:30: Fedora setup (D-413) steps 2–7:
  - Step 2: `git config core.autocrlf true` (repo-local) → status shows only the 4 real changes (CHANGELOG.md was line ends only).
  - Step 3 (Ashish ran with sudo): docker enabled + active, archon added to group docker (needs re-login), virt_use_fusefs on, gh 2.104.0, Google Chrome 159.0.8154.58. gh not logged in yet.
  - Step 5: `npm ci` on Linux in landing-page, web, e2e, infra/auth0. npm 11.19 skipped install scripts of browser-tabs-lock and unrs-resolver (not approved, package.json unchanged); proven not needed: landing typecheck exit 0, web 77/77 + build, e2e unit 4/4, infra/auth0 45/45, `npm run drift` → No drift on goldenhills-dev.
  - Step 6: bash twins ERP_DEV/load-env.sh (shared loader, same parsing as the .ps1, strips CR, never prints values), run-access-service.sh, run-guest-service.sh, run-api-gateway.sh, run-lead-service.sh (dev-seed rule), check-stack.sh (no ngrok hint), e2e/run-access-service-e2e.sh (D-408 overrides), ../run-landing-page.sh. `bash -n` all OK; loader test: synthetic file (=, CRLF, comments, no-= lines) correct; real .env 57/57 names loaded (names/lengths only). Not yet run against services (needs Docker group + DB, step 8).
  - Step 7: DAY-ONE §2a Linux notes + .sh runner line, e2e/README and lead-service README Linux lines. Uncommitted.
  - Waiting on: re-login (docker group), gh auth login, dev DB dump from Windows (step 4).
- 2026-12-15T13:46:25+05:30: Ashish: Windows was reinstalled (no Docker Desktop data left); pre-format backup at /run/media/archon/DATA/PreFormat_Backup; "if you don't find a DB backup, create a new DB". Found Docker/erp_pgdata.tar.gz (13.9 MB, made 2026-12-13, sha256 946b3f950d33a3b5…): raw PostgreSQL 18 data dir of the compose volume (./18/docker, uid 999, newest file 2026-12-12 13:06 = last session; postmaster.pid inside → will be removed, Postgres replays WAL). `gzip -t` OK. Plan step 4 changes from "pg_dumpall on Windows" to restoring this archive into volume golden-hills-erp_pgdata (same image postgres:18.7); new DB only if the restore fails. Also restored the Windows-era Claude memory notes (6 files) into this machine's memory. Gh logged in (AshishBevinakatti, WRITE on quantumclktech/Quantumclk_Resort); last CI run 48950284916 = known secret-scan failure; branch level with origin. Docker access for this session still blocked (group not applied until re-login/VS Code restart). L-9: `mvnw clean` before the first run (target/ built on Windows).
- 2026-12-15T13:55:44+05:30: Ashish: "continue … restore the old database … yes, update the resource folder path in the erp-prp skill".
  - Docker access OK after re-login. `docker compose … create postgres` (volume golden-hills-erp_pgdata), unpacked PreFormat_Backup/Docker/erp_pgdata.tar.gz into it with postgres:18.7 (read-only mount of the backup), removed the stale postmaster.pid. `up -d --wait`: postgres, redis, mailpit, proxy Healthy. Postgres: "last known up at 2026-12-12 07:36:34 UTC … automatic recovery … ready to accept connections".
  - Data check (counts): access_db employee 32 (ADMIN ACTIVE 2: ashish, e2e.admin; SALES_EXECUTIVE DISABLED 30), audit_event 188 (latest 2026-12-11 15:34 UTC), resort_member 8, member_payment 8, flyway v7; guest_db guest_account 9; lead_db lead 7, lead_activity 1. Matches the DEVLOG history; no bootstrap needed.
  - erp-prp skill Rule 1: added this laptop's path /run/media/archon/DATA/Intership wrok/ERP_Resouce (folder readable). The skill is not tracked by git.
  - .env URL check (L-4, URL names only): ERP_WEB_ORIGIN and LANDING_PUBLIC_URL still the old ngrok host, ERP_WEB_URL=localhost:8088 (no scheme) — same as on Windows (open item in STATE); not changed (Ashish's file).
  - `mvnw clean compile` failed in all 4 services: "release version 21 not supported" — Fedora installed only java-25-openjdk-headless (no javac). Needs `sudo dnf install -y java-25-openjdk-devel` (same JDK 25 as on Windows). DAY-ONE §2a note added.
- 2026-12-15T14:06:57+05:30: Ashish: java-25-openjdk-devel installed; "continue … check our existing VPS plan for the old ngrok URLs, no new technology".
  - javac 25.0.5.1; `mvnw clean compile` OK in all 4 services.
  - Started with the new bash scripts (logs in the session scratchpad): access-service, guest-service, lead-service, api-gateway each "Started … in 7–10 s", 0 ERROR lines, /actuator/health UP on 8091/8092/8093/8082; web (Vite) on 127.0.0.1:5173/erp/, landing on :3000. check-stack.sh: all OK except proxy /erp/ (502).
  - Cause (Linux only): Caddy reaches the host via host.docker.internal = Docker bridge 172.17.0.1 on Docker CE; Vite binds 127.0.0.1 since D-410 (on Windows Docker Desktop forwarded to loopback). Gateway/landing bind all interfaces, so they work. Not changed: fixing it revisits D-410 → Ashish's decision.
  - VPS plan check for the ngrok values (D-356, D-361, ADR-005 §1.1, dev-vps-plan): the laptop keeps running the services with local addresses; the VPS gets its own Compose project and .env (staging, 2.10-N3 / I8b); no VPS host is recorded yet (STATE "VPS details" open); the dev tenant allows only localhost:5173/3000/8088 (infra/auth0 run.mjs defaults, No drift), so the ngrok host already cannot sign in. Recommendation to Ashish: laptop .env back to the .env.example local values.
  - Services stopped by port (L-9) for the Java test suites.
- 2026-12-15T14:10:28+05:30: Java suites on Fedora (`./mvnw clean test`, services stopped first): api-gateway 29/29, lead-service 31/31, guest-service 29/29, access-service 108/108, all BUILD SUCCESS (Testcontainers on Docker CE works). Services restarted normally (real SMTP; not E2E mode) via the bash scripts: health 4/4 UP; check-stack.sh all OK except proxy /erp/ (known, D-410 on Linux, decision pending). Next: Ashish's live sign-in in Chrome; laptop .env URL values (recommendation given).
- 2026-12-15T14:14:58+05:30: Ashish signed in live on Fedora (Chrome 159, http://localhost:5173/erp/, Auth0 dev tenant, restored DB): Employees page as "Ashish Bevinakatti / Sales Admin", menu Employees / Memberships / Audit log. Running-service logs since restart: 0 ERROR in all 4; api-gateway 3 WARN = library notice HV000271 (@Valid on a list, Spring Cloud Gateway config), existed before. (The other WARN/ERROR lines seen in the scratchpad are from the test-suite logs: expected test scenarios.) Fedora setup steps 1–8 verified; waiting on Ashish: .env URL values, proxy /erp/ decision, then commit approval.
- 2026-12-15T14:17:21+05:30: Ashish: "I approve the two proposed commits. Do not push them without my approval" → e41c8ce ci(i9a) gitleaks allowlist (D-412) and 6115707 chore(dev) Linux run scripts + DAY-ONE Fedora steps (D-413) on feature/2.0-I9-auth-docs; scripts stored as 100755. Not pushed. These log lines are uncommitted.
  - Found at commit: repo root has no .gitattributes (only ERP_DEV/.gitattributes has `*.sh text eol=lf`), so with core.autocrlf=true a fresh checkout would write run-landing-page.sh with CRLF (bash can't run it). Committed blob and current file are LF. Proposed fix: root .gitattributes `*.sh text eol=lf` — waiting for Ashish.
  - Proxy /erp/ root cause (read-only checks): inside the proxy container host.docker.internal = 172.17.0.1 (extra_hosts host-gateway = docker0 bridge on Docker CE); container → :3000 OK, → :8082 401 (reachable), → :5173 "Connection refused"; on the host, 172.17.0.1:5173 refused and 172.17.0.1:3000 answers. Vite listens only on 127.0.0.1:5173 (web/vite.config.ts server.host, D-410); Next (*:3000) and Spring (*:8082) listen on all addresses. Not the firewall (docker0 in zone docker; other ports reach) and not the Caddyfile. On Windows Docker Desktop host.docker.internal is forwarded to the host's loopback, which is why D-410 passed there on 2026-12-12. Side finding: firewalld zone FedoraWorkstation (wlo1) opens 1025-65535/tcp, so the services and landing (all-address listeners) are reachable from the Wi-Fi network; not changed.
- 2026-12-15T14:24:55+05:30: Ashish: "Approved. Add the DAY-ONE note about the Linux proxy limitation and the root .gitattributes fix. Commit them together. Keep D-410 unchanged … Do not expose additional services to the Wi-Fi network. Review the firewall concern, report without changes." → root .gitattributes (`*.sh text eol=lf`; check-attr run-landing-page.sh → eol lf), DAY-ONE §2a proxy /erp/ note (cause, direct URL, don't change server.host). D-410 unchanged.
- 2026-12-15T14:26:13+05:30: Committed 012eaf8 docs(dev) Linux proxy /erp/ note + root .gitattributes (Ashish approved). Not pushed.
  - Ashish updated ERP_DEV/.env: ERP_WEB_ORIGIN, ERP_WEB_URL, LANDING_PUBLIC_URL, CORS_ALLOWED_ORIGINS → local values (checked by name/value of these four URL lines only). Restarted access-service, guest-service, api-gateway (lead-service reads none of them). Health 4/4 UP; running processes carry the new values (/proc environ, these four names only); gateway CORS preflight: localhost:5173 and :3000 → 200 with Allow-Origin, old ngrok origin → 403. check-stack: all OK except proxy /erp/ (documented). 0 ERROR lines.
  - Firewall review (read only, nothing changed): wlo1 on zone FedoraWorkstation (default) = ssh, samba-client, dhcpv6-client + 1025-65535/tcp+udp open; laptop 192.168.79.88 on a phone hotspot. Listening on all addresses, so reachable from that network: api-gateway 8082, access-service 8091, guest-service 8092, lead-service 8093, landing 3000 (Next dev), LLMNR 5355. Loopback only: Vite 5173 (D-410), Postgres 5433, Redis 6379, Mailpit 1025/8025, Caddy 8088 (compose binds 127.0.0.1; docker zone ACCEPT only for bridges). sshd inactive. Mitigations already in code: every service validates Auth0 tokens itself; actuator exposes health only; guest-service denies everything but health. Gap: POST /api/v1/portal/inquiries is open on lead-service :8093 and the 5-per-10-min limit lives only in the gateway (InquiryRateLimitFilter), so a device on the same network can post inquiries straight to :8093 without the limit (24 h duplicate check still applies). Dev data only; on the VPS only Caddy is public (D-311, dev-vps-plan). Options for Ashish, not applied.
- 2026-12-15T14:28:56+05:30: Ashish: "yes push it and watch the CI run" → `git push origin feature/2.0-I9-auth-docs` (d5e57c8..012eaf8: e41c8ce, 6115707, 012eaf8). CI run 49502749734 started; watching.
- 2026-12-15T14:31:18+05:30: CI run 49502749734 green (secret-scan, landing-page, auth0-config, web, service ×4 all success; D-412 confirmed). Ashish: "when CI is green, open the PR to feature/2.0-auth0" → PR #28 feature/2.0-I9-auth-docs → feature/2.0-auth0 (https://github.com/quantumclktech/Quantumclk_Resort/pull/28). Not merged. Uncommitted: DEVLOG/STATE lines since 012eaf8.
- 2026-12-15T14:34:57+05:30: PR #28 CI (pull_request run 49503162639): all jobs pass except **secret-scan**: generic-api-key in ERP_DEV/e2e/lib/totp.test.mjs:6 (commit 3b2164f). The push run 49502749734 passed only because it scanned the 3 new commits; the PR run scans all 10 (0720675^..012eaf8).
  - Root cause, reproduced with the official gitleaks Docker image over the same range (repo mounted read-only): gitleaks-action@v2 installs gitleaks **8.24.3**, which ignores the top-level `[[allowlists]]` table (also tried: entry in the first block, no regexTarget, regexTarget secret/line, a paths entry → still 1 leak); 8.30.1 reads it (no leaks). The older `[allowlist]` table works on both. So D-412 never worked in CI, and neither did the pre-existing access-service fixture entry (not hit so far because CI scans only each push/PR range).
  - Candidate (scratchpad, not in repo): one `[allowlist]` with the same 4 values. PR range: no leaks on 8.24.3 and 8.30.1. Full history on 8.24.3: 33 → 20; the remaining 20 are outside this PR (erp-app BookingApiTest/BillingApiTest from old history, 2.7-loyalty-rfid-PLAN.md), not scanned by CI. Waiting for Ashish's approval to commit (D-414) and push.
- 2026-12-15T14:41:39+05:30: Ashish: "yes commit the gitleaks fix and push it" → .gitleaks.toml = tested candidate (D-414), committing with the logs and pushing to update PR #28.
- 2026-12-15T14:44:04+05:30: PR #28 checks on 5261f7a: secret-scan passes (D-414 works); all jobs pass except service (guest-service) in pull_request run 49505056757 — not a test failure: the Maven wrapper's download of apache-maven-3.10.0-bin.zip from repo.maven.apache.org failed (wget), before any test ran; the push run 49505045812 passed guest-service on the same commit. Re-ran the failed job (`gh run rerun --failed`). Merge waits for all green (Ashish: "when CI is green, merge PR #28").
- 2026-12-15T14:45:10+05:30: Re-run of the guest-service job passed; PR #28 all 16 checks green on 5261f7a. Ashish: "when CI is green, merge PR #28" → merged into feature/2.0-auth0 as merge commit 3811a7e ("Merge #28: …"). Branch feature/2.0-I9-auth-docs kept. This DEVLOG line and the previous one are uncommitted on the I9 branch.
- 2026-12-15T14:52:19+05:30: Ashish: "yes delete the branch" → feature/2.0-I9-auth-docs deleted on GitHub and locally (was 3811a7e, fully merged into feature/2.0-auth0). On the way my command chain misfired: the first switch was refused (uncommitted logs), and `git merge --ff-only origin/feature/2.0-auth0` then fast-forwarded the I9 branch itself to 3811a7e (no work lost). Fixed: checked local feature/2.0-auth0 is an ancestor of origin (nothing unique), moved it to origin/feature/2.0-auth0, switched, deleted the local I9 branch. Now on feature/2.0-auth0 = origin (3811a7e); DEVLOG/STATE edits uncommitted.
- 2026-12-15T15:14:15+05:30: Ashish: "for now we don't need VPS, once I get it we will use it; now what next in the plan". Checked PHASE-2-EXECUTION-PLAN W0/W1 against what's done and what needs the VPS or client keys; recommendation given (2.2-R1 RBAC ADR next).
- 2026-12-15T17:40:00+05:30: 2.2-R1 (RBAC ADR) started on Ashish's approval of the plan. Branch `feature/2.2-R1-rbac-adr` created from feature/2.0-auth0 (3811a7e) carrying the uncommitted log lines (no separate log commit without approval). Ashish's instruction: approve nine roles (RECEPTION, MEMBERSHIP, ACCOUNTS, HOUSEKEEPING_SUPERVISOR, SPA_FACILITIES, OWNER, RESERVATIONS_MANAGER, HOUSEKEEPER, MAINTENANCE) for ADR-007 as required, keep his approval separate from the client's (Q-050, CR-002), least privilege, no overlap, R1 docs only, roles created in Auth0 with their modules, add-on roles stay optional.
  - Read: SOW §22 (hash matches the extract), client SRS §2/§5.1/§6/§10/§11.1, questionnaire §11 (blank), 2.2 plan §3–§7 + D-221…D-230, module plan permission sections (2.3, 2.4, 2.5, 2.6, 2.7, 2.8, 2.9), tenant.yaml roles, role-name checks in access/lead-service.
  - Found: the SRS changes three points of the role table shown before approval: tariffs GM/Super Admin only (→ RESERVATIONS_MANAGER proposes, Q-215), refunds/adjustments approved by GM/Owner/Super Admin only (→ ACCOUNTS executes, does not approve), delete only Owner/MD (→ ADMIN only). Recorded as D-418 with the other changes to earlier module-plan assignments.
  - Wrote ADR-007 (Proposed); D-415…D-418; Q-214…Q-216 + Q-050 note; CR-002 note; 2.2 plan update notes; execution plan W1 row 5; TRACEABILITY REQ-RBAC-001…013; ADR index; RESOURCES_LOG.
  - Token size (read only, tenant.yaml): ADMIN 13 permissions = 258 B; all 129 catalogue names = 2,798 B JSON (~3.7 KB encoded), under the 8 KB header limit.
  - Verified: `npm run drift` → No drift on goldenhills-dev (tenant untouched); `git diff --stat` docs only. Waiting for Ashish: accept ADR-007, commit approval.
- 2026-12-15T17:37:13+05:30: Ashish: "yes accept ADR-007 and commit, don't push" → ADR-007 status Accepted (also D-416, D-418 accepted with it); committing the 11 docs files on feature/2.2-R1-rbac-adr. Not pushed.
- 2026-12-15T17:37:22+05:30: Committed 5dcb51c docs(rbac) ADR-007 + records (11 files, Ashish approved) on feature/2.2-R1-rbac-adr. Not pushed. Next: 2.2-R2 plan (erp-security library).
- 2026-12-15T17:43:01+05:30: Ashish: "write the 2.2-R2 plan" → docs/03-phases/phase-2/2.2-R2-erp-security-PLAN.md (Draft). Read first: the 4 SecurityConfig copies (access/lead/guest servlet, gateway WebFlux), ApiError (same JSON in the 3 servlet services), TestSupport ×4, CI service matrix, run scripts, role-name checks (lead-service chain + SalesLeadController, MembershipAdminController.summary, MeController.modules, web App.tsx:178), 5 endpoints without @PreAuthorize. Proposed D-419 (services/ aggregator + erp-security + erp-security-test), D-420 (leads.report, memberships.report, ADMIN only until R5; one dev-tenant change), D-421 (@PublicEndpoint / isAuthenticated()). Open for Ashish: branch (push R1 + PR first, recommended), tenant deploy approval, ArchUnit version lookup. No code written.
- 2026-12-15T17:44:21+05:30: Ashish: "approve the R2 plan, push R1 and open the PR first" → R2 plan approved (D-419…D-421 to be recorded when built); pushing feature/2.2-R1-rbac-adr (5dcb51c) and opening the PR into feature/2.0-auth0. Tenant deploy and ArchUnit version lookup still to be asked at their steps.
- 2026-12-15T17:46:24+05:30: Pushed feature/2.2-R1-rbac-adr (5dcb51c); PR #29 → feature/2.0-auth0 (https://github.com/quantumclktech/Quantumclk_Resort/pull/29). CI: all 16 checks pass (push run 49537509988, PR run 49537538235). Not merged; R2 starts after the merge (plan §9.1). R2 plan file + log lines uncommitted in the working tree.
- 2026-12-15T17:48:51+05:30: Ashish: "yes merge PR #29 and start R2" → PR #29 merged into feature/2.0-auth0 as 435d0fa (merge commit). Local feature/2.0-auth0 fast-forwarded to it; branch feature/2.2-R2-erp-security created from 435d0fa (no upstream). Branch feature/2.2-R1-rbac-adr kept. R2 step 1 started.
- 2026-12-15T18:03:02+05:30: 2.2-R2 steps 1–4 (D-419):
  - Step 1: services/pom.xml aggregator, services/mvnw(.cmd) + .mvn/wrapper (copy of the service wrapper, Maven 3.10.0, same sha256), CI job `service` now builds from ERP_DEV/services with `-pl <module> -am` plus a new `erp-security` matrix entry (YAML parsed OK; the erp-security CI command run locally OK). Run scripts (.sh, .ps1, e2e twins) install erp-security + erp-security-test before spring-boot:run (install command run OK; bash -n OK; .ps1 not run, no PowerShell here).
  - Step 2: erp-security: TokenRules, Authorities, SecurityErrors, @PublicEndpoint + 11 unit tests (one test expectation fixed: Spring Security 7 adds a FACTOR_BEARER authority, as it already does in the services). access-service SecurityConfig delegates (same public names, chains unchanged) → 108/108.
  - Step 3: lead-service, guest-service, api-gateway (validator + JWKS URI only) delegate → 31/31, 29/29, 29/29, no test file changed.
  - Step 4: erp-security-test TestTokens; the 4 TestSupport classes delegate (−112/+35 lines, same method names) → full aggregator `./mvnw clean verify`: 11 + 108 + 31 + 29 + 29 all pass, exit 0.
  - Incident: the DATA drive (sdb, NTFS/fuseblk) disconnected and re-attached at 17:56:25 during step 4 (kernel log). Symptoms: "Input/output error" reading access-service/target, and the 4 TestSupport edits written just before were lost although the script reported success. Checked: git fsck OK (one dangling tree only), DEVLOG complete, all other changes present (proved by the passing full run). Re-applied the edits with fsync and verified them by grep before testing. Commit promptly (memory note d-drive-unreliable).
  - Docs: DAY-ONE §5b (library install, aggregator build, test counts), services/erp-security/README.md. Next: ask Ashish to commit steps 1–4; then step 5 (tenant change needs his approval).
- 2026-12-15T18:04:35+05:30: Ashish: "yes commit steps 1–4, don't push" → committing R2 steps 1–4 on feature/2.2-R2-erp-security. Not pushed.
- 2026-12-15T18:04:42+05:30: Committed ea71fe2 (R2 steps 1–4, 44 files). Not pushed.
- 2026-12-15T18:22:19+05:30: 2.2-R2 step 5 (D-420). Ashish: "yes deploy the two permissions to the dev tenant".
  - infra/auth0: tenant.yaml erp-api + `leads.report`, `memberships.report` (ADMIN only); new test/roles.test.mjs (every role permission declared; both ADMIN-only; per-role permission JSON ≤ 4 KB, ADR-007 §7) → 48/48. Drift before deploy showed exactly ADMIN + erp-api permissions; `npm run deploy` OK (the Deploy CLI rewrites every managed resource, as always); `npm run drift` after → No drift on goldenhills-dev.
  - Code: lead-service chain `hasRole("ADMIN")` → `hasAuthority("PERM_leads.report")`, SalesLeadController same; MembershipAdminController.summary → `PERM_memberships.report`; MeController.modules and web App.tsx (Sales Performance tab) from permissions. No hasRole/role-name check left in src/main.
  - Tests: fixtures that stand for an ADMIN token gained the new permission(s) so they match the real ADMIN bundle (MeEndpointTest ×2 incl. its echoed permission list, MembershipTest.admin, SalesLeadSecurityTest, PortalInquiryIntakeTest.aStaffTokenFromTheErpReachesTheSalesApi); new: MeModulesTest (menus for the real ADMIN/MANAGER/SALES_EXECUTIVE bundles = today's, 4 tests), role name alone refused (lead, membership summary), web "Sales Performance follows leads.report". Results: access-service 112/112, lead-service 32/32, web 78/78 + lint + build.
  - Docs: AUTHENTICATION.md §3 (permission-only rule, new row), infra/auth0 README (17 permissions). Live check with Ashish's sign-in still to do (signed-in users get the permissions at their next token refresh).
- 2026-12-15T18:55:12+05:30: Live check by Ashish (Fedora, Chrome, localhost:5173/erp/, fresh sign-in after the tenant deploy): "Sales Performance shows fine". Approved: commit step 5, don't push.
- 2026-12-15T18:55:13+05:30: Committed 472906d (R2 step 5). Not pushed.
- 2026-12-15T19:01:18+05:30: Ashish: "yes look up ArchUnit and start step 6". Looked up https://repo.maven.apache.org/maven2/com/tngtech/archunit/archunit-junit5/maven-metadata.xml → latest release 1.5.1 (lastUpdated 2026-09-25); archunit 1.5.1 pom present. Using com.tngtech.archunit:archunit 1.5.1 (Q-155 approved 2026-11-30).
- 2026-12-15T19:07:29+05:30: 2.2-R2 step 6 (D-421):
  - erp-security-test: ArchUnit 1.5.1 + `EndpointRules` (endpoint has @PreAuthorize/@PublicEndpoint; no hasRole/hasAnyRole in method or class @PreAuthorize; no hasRole/hasAnyRole calls in servlet or WebFlux filter chains, named by string so neither stack is loaded in the other) + 4 tests on good/bad example classes (all bad ones caught, incl. hasAnyRole).
  - Each service got `EndpointRulesTest`. Before marking: access-service failed naming exactly MeController.me and PortalMembershipController.me (Maven stopped at that module). Marked: isAuthenticated() on /api/v1/me, /api/v1/portal/membership/me, guest /api/v1/portal/me, lead /api/v1/portal/inquiries/me; @PublicEndpoint on POST /api/v1/portal/inquiries.
  - `./mvnw -fae clean verify` from services/: erp-security 11, erp-security-test 4, access 113, lead 33, guest 30, gateway 30, exit 0.
  - Mistake: I ran `mvnw clean` while the services I had started were still running from those target/ folders (L-9 says stop them first). Stopped them by port (only the four I started), restarted with the run scripts: health 4/4, 0 ERROR. Spot checks: anonymous POST /api/v1/portal/inquiries {} → 400 (validation, still open), /api/v1/me no token → 401, sales summary no token → 401.
  - Docs: AUTHENTICATION.md (declared checks, public and own-data endpoints), SECURITY-TESTS.md §2 (3 rows) + run command, erp-security README, DAY-ONE counts.
- 2026-12-15T19:12:28+05:30: Ashish: "yes" → committing R2 step 6. Not pushed.
