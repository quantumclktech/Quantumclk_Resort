# Day One — new developer guide

- Last checked: 2026-11-15, end of increment 1: **followed literally from a clean clone** (landing page, infrastructure, both services, web app, first-admin sign-in, and every README test command). Commands marked ✅ were run.
- Linux (Fedora 45) steps added 2026-12-15 (D-413): §2a and the `.sh` scripts in §5b, checked on Fedora 45 with the repo on an NTFS drive shared with Windows.
- Sign-in steps rewritten for Auth0 and checked from a clean clone on 2026-12-11 (2.0-I9a): landing typecheck, compose config, AUTH0-SETUP §A4 drift, web tests + build, e2e unit tests, gateway and access-service tests, sign-in page up to the Auth0 email step. Not re-run: the first-admin steps on a fresh database (would wipe the shared dev data) and §5c.

## 1. What you are working on
The Golden Hills Resort ERP, built by QuantumCLK Technologies. Phase 1 connects the public website (guest registers and inquires) to the staff ERP (employees sign in with Auth0, a hosted service; Sales Executives claim leads). Read in this order: `docs/README.md` → `phase1_plan.md` → `ARCHITECTURE.md` → `identity/AUTHENTICATION.md` (staff sign-in) → `identity/AUTH0-SETUP.md` (connect your laptop) → `identity/MEMBER-LOGIN.md` (website members).

## 2. Prerequisites
| Tool | Version | Why |
|---|---|---|
| Git | any recent | |
| Node.js | ≥ 20.9 (✅ checked with 24.22.0) | landing page; staff web later |
| Java | 21 or newer (✅ built with JDK 25; code targets 21) | backend services |
| Maven | not needed: `ERP_DEV/services/mvnw` and each service's `./mvnw` (Maven 3.10.0, sha256-checked) | backend builds |
| Docker + Compose v2 | ✅ checked with Docker 29.9 / Compose 5.5 | PostgreSQL, Redis, Mailpit, Caddy proxy, Kafka (sign-in is on Auth0, hosted) |

## 2a. Linux notes (Fedora; checked on Fedora 45, D-413)
- Docker: install Docker CE with the Compose plugin, then `sudo systemctl enable --now docker` and `sudo usermod -aG docker $USER`, then log out and back in once (until then `docker info` says *permission denied*).
- Repo on an NTFS/exFAT drive (for example one shared with Windows) with SELinux enforcing: `sudo setsebool -P virt_use_fusefs 1`, or Postgres and Caddy can't read their bind-mounted files (`infra/postgres/init`, `infra/proxy/Caddyfile`).
- Same checkout used from Windows and Linux: `git config core.autocrlf true` in the repo, so Windows line ends don't show as changes. `node_modules` holds OS-specific binaries: run `npm ci` again in each Node project (landing-page, web, e2e, infra/auth0) after switching OS.
- Java: Fedora may ship only the runtime (`java-25-openjdk-headless`); `./mvnw` then fails with *"release version 21 not supported"* because there is no `javac`. Install the full JDK: `sudo dnf install -y java-25-openjdk-devel` (`javac -version` must work).
- Proxy path `/erp/` (http://localhost:8088/erp/) gives **502 on Linux**, and `check-stack.sh` shows it DOWN: expected, not a bug. Caddy runs in Docker and reaches the host through `host.docker.internal`, which Docker on Linux maps to the bridge address `172.17.0.1`; the staff web dev server listens only on `127.0.0.1` (D-410), so it refuses that connection. (Docker Desktop on Windows forwards `host.docker.internal` to the host's loopback, so the path works there.) Open the staff ERP directly at http://localhost:5173/erp/; remote testing uses the VPS. Don't change `server.host`: listening beyond loopback would also open the dev server to the Wi-Fi network.
- E2E tests (§5c) need Google Chrome installed (`google-chrome-stable`).
- npm 11 skips package install scripts unless approved; the two it lists here (`browser-tabs-lock`, `unrs-resolver`) are not needed: typecheck, tests and builds pass without them.

## 3. Get the code
```bash
git clone https://github.com/quantumclktech/Quantumclk_Resort.git
cd Quantumclk_Resort
git switch develop                      # work branches start here
git switch feature/2.0-auth0            # the Auth0 sign-in work, until it is merged into develop
```

## 4. Landing page (public website)
```bash
cd landing-page
npm ci
npm run typecheck     # ✅ exit 0 on 2026-11-15
npm run dev           # http://localhost:3000
```
- `npm run lint` currently reports 4 errors that were already there (Q-004). Don't fix them as a side job, because the landing page is frozen in Phase 1.
- Website calls go to the gateway (:8082) through the proxy (`landing-page/.env.example`). Until §5b is running, member sign-in and inquiry forms show a connection error. That is expected.
- If `node_modules` is a symlink to a folder outside the project, `npm run build` fails with *"Symlink … points out of the filesystem root"*. Use a real `npm ci` install instead.

## 5. Local infrastructure (increment 1, slice S1)
1. Copy the variable names from `ERP_DEV/.env.example` into `ERP_DEV/.env` (git-ignored; create it if missing) and give every secret a value:
   ```bash
   python -c "import secrets; print(secrets.token_hex(32))"    # passwords; on Linux/macOS: python3
   openssl rand -base64 32                                      # MEMBERSHIP_PROOF_KEY, MEMBERSHIP_ID_HASH_KEY (must be base64)
   ```
   Leave the `AUTH0_*`, `WHATSAPP_*`, `BOOTSTRAP_ADMIN_*` and `E2E_*` lines empty for now: they come from AUTH0-SETUP (step 3 below).
2. Start everything from the repo root:
   ```bash
   docker compose --env-file ERP_DEV/.env -f ERP_DEV/infra/docker-compose.yml up -d --wait
   ```
   ✅ Expected: `postgres`, `redis`, `mailpit`, `kafka` and `proxy` (Caddy, one public origin split by path) `Healthy`, and the one-shot `kafka-init` listed (checked 2026-12-26 with Kafka; first checked 2026-12-12; `docker compose ps` shows the proxy as `Up` only, because it has no health check of its own). The project name is fixed (`golden-hills-erp`): a second clone on the same machine shares these containers. A missing secret stops compose with `required variable … is missing a value`.
3. Look around:
   - Sign-in (staff and members) runs on the Auth0 dev tenant. Follow [AUTH0-SETUP §A](../02-architecture/identity/AUTH0-SETUP.md): ask Ashish for the `AUTH0_*` values by name, fill `web/.env` and `landing-page/.env.local`, then `npm run drift` in `ERP_DEV/infra/auth0` must say `No drift`.
   - Mailpit (all dev emails land here): http://localhost:8025
   - Kafka (events between services, [ADR-008](../02-architecture/adr/ADR-008-events-kafka-outbox.md)): `localhost:9092`. `kafka-init` creates the topics from `infra/kafka/topics.txt` and exits; this takes about 30 s after `up` returns. Check:
     ```bash
     docker exec golden-hills-erp-kafka-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list | grep -v '^__' | wc -l
     ```
     ✅ Expected: `16` (8 topics + their `.dlq` twins; checked 2026-12-26). Kafka uses about 400 MB (`docker stats`; limit 1 GB). It holds no business data: `docker compose … stop kafka` when you don't need it, and deleting the `kafkadata` volume is safe. The `[error][cds] … shared archive file` lines at the top of its log are a harmless JVM start-up message.
   - PostgreSQL: `localhost:5433` (not 5432); databases `access_db` (user `access_svc`), `guest_db` (user `guest_svc`), `lead_db` (user `lead_svc`) and `pms_db` (user `pms_svc`, 2.3-M2). A volume created before 2026-12-26 has no `pms_db`; put `PMS_DB_PASSWORD` in `ERP_DEV/.env` (generate it with the command at the top of `.env.example`), then create it once: `docker exec golden-hills-erp-postgres-1 psql -U postgres -c "CREATE ROLE pms_svc LOGIN PASSWORD '<PMS_DB_PASSWORD>'" -c "CREATE DATABASE pms_db OWNER pms_svc" -c "REVOKE ALL ON DATABASE pms_db FROM PUBLIC"` (done this way on 2026-12-26). A volume created before 2026-11-16 has no `guest_db`; create it once: `docker exec golden-hills-erp-postgres-1 psql -U postgres -c "CREATE ROLE guest_svc LOGIN PASSWORD '<GUEST_DB_PASSWORD>'" -c "CREATE DATABASE guest_db OWNER guest_svc"`.
4. Stop: `docker compose --env-file ERP_DEV/.env -f ERP_DEV/infra/docker-compose.yml down`. Add `-v` to also delete the dev data, (the init script then recreates the databases on the next start).

## 5b. Run the ERP locally (after §5)
Once (and again after pulling changes to `ERP_DEV/services/erp-security*`), install the shared security library: every service depends on it (2.2-R2, D-419). The runner scripts below do this for you.
```bash
(cd ERP_DEV/services && ./mvnw -q -pl erp-security,erp-security-test install -DskipTests)
```
Build and test one service together with the library: `(cd ERP_DEV/services && ./mvnw -pl access-service -am verify)`; all of them: `(cd ERP_DEV/services && ./mvnw verify)`. Expected on 2026-12-25 (access-service, erp-security, erp-security-test; the others counted 2026-12-21/22): erp-security 29, erp-security-test 15, access-service 319, lead-service 41, guest-service 36, api-gateway 36 tests, `BUILD SUCCESS`. Stop running services by port first (L-9).

In five terminals, with `set -a; . ERP_DEV/.env; set +a` first in each backend terminal:
```bash
(cd ERP_DEV/services/access-service && ./mvnw spring-boot:run)   # :8091
(cd ERP_DEV/services/guest-service  && ./mvnw spring-boot:run)   # :8092 (member accounts + welcome email)
(cd ERP_DEV/services/api-gateway   && ./mvnw spring-boot:run)    # :8082
ERP_DEV/run-pms-service.sh                                         # :8096 rooms (2.3-M2); needs PMS_DB_PASSWORD and pms_db
(cd ERP_DEV/web && npm ci && npm run dev)                        # http://localhost:5173/erp/
```
Or with the runner scripts, one terminal each (they load `ERP_DEV/.env`): Linux/macOS `ERP_DEV/run-access-service.sh`, `ERP_DEV/run-guest-service.sh`, `ERP_DEV/run-api-gateway.sh`, `ERP_DEV/run-lead-service.sh` (adds dev sample leads), `ERP_DEV/run-pms-service.sh` (rooms, :8096), `./run-landing-page.sh`; then `ERP_DEV/check-stack.sh` prints OK/DOWN like the PowerShell one below. On Windows, one PowerShell window each: `ERP_DEV\run-access-service.ps1`, `ERP_DEV\run-guest-service.ps1`, `ERP_DEV\run-api-gateway.ps1`, `ERP_DEV\run-lead-service.ps1` (adds dev sample leads), `ERP_DEV\run-pms-service.ps1`, `run-landing-page.ps1` (they load `ERP_DEV/.env`). `ERP_DEV\check-stack.ps1` then prints OK/DOWN for Docker, Postgres, each service and each proxy path; it changes nothing. The staff ERP dev server listens on `127.0.0.1:5173` (Q-213, D-410), so the proxy `/erp/` path and this script can reach it; open it as http://localhost:5173/erp/ as before. Phone testing: `ngrok http 127.0.0.1:8088 --url=<host>` (infra/proxy/Caddyfile; add the host to the Auth0 app URLs, infra/auth0/README.md).
**First admin (once per fresh database):** set `BOOTSTRAP_ADMIN_EMAIL`, `_USERNAME`, `_FIRST_NAME`, `_LAST_NAME` and `_MOBILE` in `ERP_DEV/.env` before starting access-service. On start it logs `Bootstrap ADMIN <username> is INVITED`.
1. Open the email "You've been added to the Golden Hills ERP". It goes through the SMTP in `ERP_DEV/.env`, which is Mailpit at http://localhost:8025 with the `.env.example` defaults.
2. Click the link and set a password (12+ characters).
3. Open http://localhost:5173/erp/ → **Sales Admin** → email → password.
4. Scan the QR code with an authenticator app and enter its code. Keep the recovery code Auth0 shows once.

You're the ADMIN. Under **Employees** you can add Sales Executives; each one gets the same kind of email ([AUTHENTICATION §4](../02-architecture/identity/AUTHENTICATION.md)).

## 5c. Browser tests of sign-in (optional, needs the dev tenant)
`ERP_DEV/e2e` clicks through the whole staff story in Chrome: Admin sign-in, invite → password → authenticator, Reset OTP, deactivate, the four-eyes role approval (needs a second E2E Admin) and temporary access (2.2-R6b). It runs on your machine only. Setup and the run steps, including starting access-service in its Mailpit test mode, are in [e2e/README.md](../../e2e/README.md). Expected: `14 passed` (`8 skipped` without the second E2E Admin; 3 skipped while Q-217 keeps `grants.manage` off the ADMIN role). Restart access-service normally afterwards.

## 6. Your first change
1. Create a branch: `git switch -c docs/<short-slug>`.
2. Edit a doc, keeping the "why" and the source next to each rule.
3. Add an entry to `docs/logs/DEVLOG.md` (append only) and update `docs/logs/STATE.md`.
4. Commit with Conventional Commits, e.g. `docs(core): clarify lead claim rule`. Every commit, merge and push needs the project owner's approval.

## 7. Rules you must know on day one
- Client documents live only in the resource folder (read-only); `docs/01-requirements/source-extracts/` holds hash-stamped text copies. Never commit raw client files, personal data or secrets.
- Never commit `.env`. Secrets come from environment variables; CI runs a gitleaks secret scan.
- No custom login, password, OTP or token code: Auth0 owns identity (ADR-006; Keycloak removed in 2.0-I8a).
- Phase 1 has no booking or payment features (phase1_plan.md §1.3).
