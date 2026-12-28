# Changelog

All notable changes to the Golden Hills Resort ERP. Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versions follow semantic versioning (`0.x` until production go-live, `1.0.0` at go-live). Details per change are in `ERP_DEV/docs/logs/DEVLOG.md` and `DECISIONS.md`.

## [Unreleased]

### Added
- **Names in room history and "Cleaned by"** (Q-221, D-483): the staff-login Action adds the employee's full name to the access token (`https://goldenhills/name`) and pms-service uses it; before, real sign-ins would have shown the Auth0 id. Needs the tenant deploy.
- **Room board and housekeeping E2E, User Guide draft** (2.3-M5 slice 5): `e2e/tests/housekeeping.spec.ts` (clean and pass a room on a phone-sized page while an open board follows; skipped while Q-217 lasts), two selector faults in the rooms E2E fixed, `docs/06-user-guides/user-guide.md` (room board, housekeeping on the phone, inspecting).
- **Housekeeping screens in the web** (2.3-M5 slice 4, SOW §19; D-478, D-480, D-481): menu Housekeeping with **My rooms**, the housekeeper's phone view (rooms to clean, big Start / Finish buttons, no guest details), and **Inspection** for supervisors (clean rooms waiting, oldest first, who cleaned; Pass, or Fail with a reason). Both update live; a double tap can't finish a room just started or pass the next one. A Housekeeper lands on My rooms.
- **Live room board in the web** (2.3-M5 slice 3, SOW §19; D-478, D-479, D-482, D-240): Rooms opens on the Board: a count per status that filters, tiles by zone and floor (status in words, icon and colour; waiting, being cleaned, blocked until, next block), changes from others within about a second ("Live", or "Updating every 15 s" when the connection is down); a room drawer with the allowed status changes, Block, history and block counts; Blocks as a List or a 14-day Calendar. A Manager lands on the board; the dashboard stays in the menu.
- **Housekeeping roles** (2.3-M5 slice 2; D-481, ADR-007 §2): Housekeeping Supervisor (rooms, cleaning, inspection) and Housekeeper (phone list, start/finish cleaning), given only by an Administrator with "Give roles", main department Housekeeping, named in the invite; access_db Flyway V13; Auth0 `tenant.yaml` roles and login OTP rule (device remembered 7 days); web role names and pickers. Tenant deploy waits on Q-217.
- **Room board API and live updates** (2.3-M5 slice 1, SOW §19; D-478…D-481): `/api/v1/rooms/board` (counts and tiles with the caller's allowed changes, since when, blocked until, next block), `/api/v1/rooms/stream` (server-sent events after commit, ending with the token), the room's block counts for the drawer, `/api/v1/housekeeping/inspection-queue` and `/api/v1/housekeeping/rooms` (phone list, no guest data); permission `housekeeping.tasks_read_own`; gateway route `/api/v1/housekeeping/**`, stream passed unbuffered.
- **Room blocks on the Rooms page** (2.3-M4 slice 2, web; D-475): a Block button per room (kind, dates, reason), "Out of order until …" in the status column, a Blocks tab with Extend / Release / Cancel (reason asked) and the block job's last run, and the room's blocks in its edit drawer.
- **Room blocks** (2.3-M4 slice 1, SOW §19/§20; D-472…D-476): `/api/v1/room-blocks` to take a room out of order (OOO) or out of service (OOS) for set dates with a reason; extend, release early, cancel; overlaps and occupied-today refused; the room shows OOO/OOS on its first day and comes back dirty after its last (block job every 5 min, catches up); `RoomBlocked`/`RoomUnblocked` events; a stock hook for 2.1-A4; permission `rooms.block` (ADMIN, MANAGER); pms_db Flyway V4; gateway route.
- **Room status on the Rooms page** (2.3-M3 slice 2, web; D-470): a Status column (words + colour) and filter, a per-room menu with only the changes the server allows this user (reason asked when needed; a stale tap says who changed the room and reloads), and the last 20 status changes in the edit drawer.
- **Room status engine** (2.3-M3 slice 1, SOW ERP-03/ERP-04; D-467…D-471): each room has occupancy, housekeeping and service, shown as READY/VC/VD/OC/OD/OOS/OOO; housekeeping changes follow a rule table per permission (`POST /api/v1/rooms/{id}/status`, `allowedChanges` on every room), with an append-only history, a status summary, 409 STALE for a stale tap, audited overrides, and events `RoomStatusChanged`, `RoomReady`, `CleaningRequired`. `RoomsApi.checkIn/checkOut` for the coming stays unit. pms_db Flyway V3. New permissions `housekeeping.tasks_complete`, `housekeeping.inspect`, `rooms.status_update`, `rooms.status_override` (ADMIN, MANAGER; tenant deploy waits for Q-217).
- **Room dev seed and rooms E2E** (2.3-M2 slice 4): `PMS_DEV_SEED=true` loads the D-152 room mix (36 rooms, made-up numbers) into an empty `pms_db` through the setup save; `e2e/tests/rooms.spec.ts` (guided setup or Add rooms, archive), skipped while Q-217 keeps the room permissions off the tenant's ADMIN role.
- **Guided room setup and Rooms page** (2.3-M2 slice 3, web; D-463): menu **Rooms** for `rooms.read`; with no rooms an admin gets a 4-step wizard (Golden Hills mix or scratch; types, zones and features, rooms by range / count / list with live preview tiles and duplicate marking, review), the draft kept in the browser and one all-or-nothing save; afterwards tabs for rooms, room types, zones & features and categories with add, edit, archive and restore. Catalogue module `rooms`.
- **Room master API** (2.3-M2 slice 2, SOW ERP-02 "Multiple room categories" and ERP-03; D-463…D-465): pms-service `/api/v1/rooms` (guided setup save in one transaction with an Idempotency-Key, setup status, list, bulk add with dry run, edit with version check, archive/restore with reason and the `RoomUsageCheck` guard) and `/api/v1/room-types|room-categories|room-zones|room-features` (list, add, edit, archive, restore). Migration `V2__rooms_master.sql`; audit rows for every change; `RoomTypeCapacityChanged` v1 on `rooms.events` with a JSON Schema checked in tests. `rooms.read` / `rooms.configure` now ENFORCED in the catalogue (tenant deploy waits for Q-217). Docs: `docs/04-modules/rooms.md`, api.md §4a.
- **pms-service skeleton** (2.3-M2 slice 1, ADR-009): `ERP_DEV/services/pms-service` on :8096 with `pms_db` (schemas `pms`, `rooms`), staff-token security, outbox through `erp-events`, append-only audit, ArchUnit module rule; gateway route for the room paths; run scripts; CI job `service (pms-service)`; Auth0/catalogue permissions `rooms.read` (ADMIN, MANAGER) and `rooms.configure` (ADMIN), RESERVED until slice 2 (tenant deploy waits for Q-217).
- **Platform ADR pack** (2.1-A1, 2.3-M1, 2.5-B1; D-459…D-462): ADR-008 events (Kafka + transactional outbox), ADR-009 pms-service (:8096, `pms_db`, schema per module), ADR-010 billing-service (:8095, `billing_db`, Money in paise, adapter contracts, OpenPDF).
- **Kafka for local development**: `apache/kafka:4.4.0` (KRaft, one node, 512 MB heap) in `ERP_DEV/infra/docker-compose.yml`; `kafka-init` creates the topics in `infra/kafka/topics.txt` and their `.dlq` twins; auto-create off.
- **Shared events module** `ERP_DEV/services/erp-events`: `OutboxWriter`, `OutboxRelay` (+ runner), `IdempotentConsumer`, dead-letter error handler, `outbox.sql` template, `erp.events.*` properties; tested against real Postgres and Kafka; CI job `service (erp-events)`.
- **RBAC model** (2.2-R1, ADR-007): nine more staff roles approved for the target design (client approval pending, Q-050 / CR-002); each role is created in Auth0 with its first module.
- **Shared security library** (2.2-R2, D-419): `ERP_DEV/services/erp-security` (token rules, authorities, 401/403 bodies, `@PublicEndpoint`) and `erp-security-test` (test tokens, ArchUnit endpoint rules); `ERP_DEV/services/pom.xml` builds a service with it (`./mvnw -pl <service> -am verify`).
- Auth0 `erp-api` permissions `leads.report` and `memberships.report` (ADMIN only until SALES_ADMIN, D-420).
- Build rules in every service: each endpoint has a permission check or is marked public; no role-name checks (D-421).
- **Departments and scope** (2.2-R3, D-422…D-426; SOW §22 department-level control):
  - access_db Flyway V8: `property` (GHR), 9 placeholder departments (until Q-053), `employee_assignment`; existing employees backfilled (ADMIN/MANAGER → ADMIN, SALES_EXECUTIVE → SALES).
  - `PUT /api/v1/admin/employees/{id}/assignment` (reason + step-up OTP; mover rule: a main department that needs another role must carry it, the old role is removed, sessions end) and `GET /api/v1/admin/departments`; create takes optional `primaryDepartment` / `departments`.
  - Auth0: access-service copies the scope to `app_metadata.erp_scope`; the staff-login Action puts `https://goldenhills/property_id` and `…/departments` in the staff tokens; `/api/v1/me` returns `scope`.
  - `Scope` helper in erp-security; a record outside the caller's scope answers 404 in access, guest and lead services.
  - Web: departments in the Employees roster, extra departments on Add employee, a Departments drawer.
- **Permission catalogue** (2.2-R4, D-427…D-430):
  - `erp-security` `erp/permission-catalog.json` + `PermissionCatalog`: all 17 `erp-api` permissions, each with its module, SOW §22 control and status: 11 ENFORCED, `leads.read_team` MENU, 5 lead-queue permissions RESERVED until 2.6a-L1…L5. The staff menu rules are in the same file.
  - Build checks: `PermissionRulesTest` in access, guest and lead. A service's `PERM_` codes must match the catalogue, and every guarded endpoint gets generated denied/allowed tests (D-231). infra/auth0 `catalogue.test.mjs` checks that `tenant.yaml` matches the catalogue.
  - Web: `usePermission` / `<Can>`, a "You don't have access to …" page for a link to a module the account lacks, a "no ERP screens yet" page for an account with no modules, and a 403 message.
- **Role dashboard previews** (2.2-P1, D-437): staff web "Role previews" page with sample-data home screens for the eight planned roles (Reception, Reservations Manager, Housekeeping Supervisor, Housekeeper, Accounts, Maintenance, Spa / Facilities, Owner), for `roles.assign` holders when `VITE_ROLE_PREVIEWS` is on. Frontend only: no Auth0, permission, catalogue or `/me` change.
- **Sales Admin and Membership roles** (2.2-R5, D-431…D-438):
  - Auth0 roles `SALES_ADMIN` (today's ADMIN sales set without audit, roles or all-employee management) and `MEMBERSHIP` (membership records and verification); permission `employees.manage_sales`; access_db Flyway V9 job roles.
  - A Sales Admin creates and manages Sales Executives only (403 "You can manage Sales Executives only." otherwise); an Administrator gives Sales Executive, Sales Admin or Membership from the ERP (role picker on Add employee, new *Change role* drawer).
  - A role change, department change or Reset OTP takes effect at the person's next click: the gateway refuses older tokens with 401 `PERMISSIONS_CHANGED` (Redis marker).
  - Daily Auth0 drift check in GitHub Actions (`auth0-drift.yml`) with a read-only `drift-check` app; runs once the workflow is on `main`.
- **Access governance** (2.2-R6a, D-439…D-447; D-222 assignable roles, D-224 four-eyes):
  - Auth0: permission `roles.request` (MANAGER); `roles.assign` and `employees.manage` marked sensitive, so ADMIN is the only sensitive role. `erp-security` `erp/role-bundles.json` + `RoleBundles` (role → permissions, checked against `tenant.yaml`).
  - access_db Flyway V10: `role_assignment_rule` (which permission may GIVE or REQUEST which role) and `role_request`. Create, role change and department change read the table; ADMIN is never given directly (409 `APPROVAL_REQUIRED`); MANAGER can now be given by an Administrator.
  - Role requests: `POST /api/v1/admin/employees/{id}/role-requests`, `GET /api/v1/admin/role-requests`, approve (step-up OTP) / reject / cancel; the requester can't approve their own request; four-eyes for ADMIN, refused while only one usable Administrator exists (D-443); requests expire after 7 days. `GET /api/v1/admin/role-rules`, `GET /api/v1/admin/permissions`.
  - Web: Employees tabs *Role requests* and *Permissions*, a staff page per employee (role, permissions, open request, access history), *Change role* options marked "needs approval" / "needs a second Administrator".
  - Browser E2E `four-eyes.spec.ts` and a second E2E Admin (`npm run create-admin2`, D-445).
- **Temporary grants** (2.2-R6b, D-453…D-456; D-148, D-224): one extra permission for one employee for 1 hour to 7 days, with a reason.
  - Auth0: permission `grants.manage` (ADMIN, sensitive).
  - access_db Flyway V12 `temporary_grant`; grants copied to Auth0 as user-level permissions on erp-api; a sensitive permission needs a second Administrator; revoke removes it in Auth0 first; the identity repair also sets user-level permissions.
  - `POST /api/v1/admin/employees/{id}/grants`, `GET /api/v1/admin/grants`, `GET /api/v1/admin/employees/{id}/grants`, approve, reject, cancel, revoke.
  - An expiry job every minute; deactivation ends a person's grants; `GET /api/v1/admin/permissions` adds `temporaryHolders`.

### Fixed
- `infra/docker-compose.yml` never passed `LEAD_DB_PASSWORD` to Postgres, so the first-start script on a fresh volume could not create `lead_db`; it now passes `LEAD_DB_PASSWORD` and `PMS_DB_PASSWORD`, and the script stops with a clear message if one is empty (2.3-M2).
- **Half-applied Auth0 changes** (2.2-R6a-F1, Q-219, D-448…D-452): when Auth0 refused a later call (e.g. ending sessions), a role or department change rolled back in the ERP but stayed in Auth0, so a person could get a role the ERP didn't show. Now sessions end first, a later failure puts earlier changes back, and an `identity_repair` row (access_db Flyway V11) lets the sync job set Auth0's job role and scope back to access_db. Reset OTP ends sessions before removing the authenticator. Deactivate completes when only ending the sessions is refused, and the audit says so.

### Changed
- Sales Performance, the membership summary, the `/me` menu and the web Sales Performance tab check permissions instead of the `ADMIN` role name (D-420). Same access and menus for ADMIN, MANAGER and SALES_EXECUTIVE.
- Every employee API response now includes `property` and `departments`; creating an employee writes an extra `EMPLOYEE_ASSIGNMENT_CHANGED` audit event (2.2-R3).
- `/api/v1/me` `modules` come from the permission catalogue (2.2-R4). Menus are the same for ADMIN, MANAGER and SALES_EXECUTIVE; a token holding only RESERVED permissions now gets no modules.
- CI builds each Java module from `ERP_DEV/services` with `-am` and has an `erp-security` job; run scripts install the library before `spring-boot:run`.
- The ADMIN role is shown as "Administrator" (was "Sales Admin"); the sign-in cards are unchanged (2.2-R5).

## [0.2.0] - 2026-12-02

First tagged release. Phase 1 (staff sign-in, employees, Loyalty Membership, Sales Performance) is the baseline and is described in `ERP_DEV/docs/03-phases/phase-1/`.

### Added
- **Website inquiry intake** (2.6a-L0, SOW ERP-01/ERP-04): `POST /api/v1/portal/inquiries` and `GET /api/v1/portal/inquiries/me` in lead-service; inquiry types STAY, GROUP_EVENT, MEMBERSHIP, GENERAL; required consent; honeypot; a repeat from the same guest within 24 hours joins the open lead; gap-free references `GHR-L-000001`; acknowledgement email to the guest.
- Gateway: visitor IP from `X-Forwarded-For` at `TRUSTED_PROXY_HOPS`; limit of 5 inquiries per visitor IP per 10 minutes, refused if Redis is down.
- Website: consent line and honeypot on the stay form, the room booking card and the membership form; signed-in members are asked for a phone number.
- Auth0 development tenant as code (2.0-I1): `ERP_DEV/infra/auth0/` (Deploy CLI 9.3.0) with APIs, apps, staff connection, MFA and attack protection. Not yet used by the services (Keycloak stays until 2.0-I8).
- Decision records ADR-005 (hosting, backups, monitoring, CI/CD) and ADR-006 (Auth0, supersedes ADR-002); module doc `docs/04-modules/leads.md`.

### Changed
- **Public inquiry API** (D-348): `consent: true` is required and `type` was added; replies no longer contain staff fields (`priority`, `claimedBy`, `slaDeadline` …).
- The membership page form now sends a real inquiry (it only simulated one before); email is required there.
- `develop` re-pointed to `main` (D-355).

### Fixed
- CI: Maven wrappers executable on Linux runners; web Blob test on Node 22; flaky acknowledgement-mail test.

### Removed
- Unused website components `portal-forms.tsx`, `pre-opening-form.tsx`, `profile-stays.tsx`.

### Upgrade notes
- `lead_db` migrates to **V2** automatically when lead-service starts (additive; dates and room become optional with per-type checks).
- Optional new settings: `LEAD_SMTP_HOST`, `LEAD_SMTP_PORT`, `LEAD_CONSENT_NOTICE_VERSION`, `LEAD_ACK_EMAIL_ENABLED`, `TRUSTED_PROXY_HOPS` (2 behind ngrok → Caddy, 1 with Caddy only), `INQUIRY_RATE_LIMIT`, `INQUIRY_RATE_WINDOW`; Auth0 tooling `AUTH0_DOMAIN`, `AUTH0_DEPLOY_CLIENT_ID`, `AUTH0_DEPLOY_CLIENT_SECRET`.

[0.2.0]: https://github.com/quantumclktech/Quantumclk_Resort/releases/tag/v0.2.0
