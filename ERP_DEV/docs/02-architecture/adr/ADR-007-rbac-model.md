# ADR-007: Staff RBAC model on Auth0 and the approved staff roles

- Status: **Accepted** (2026-12-15, unit 2.2-R1; accepted by Ashish the same day).
- Builds on: [ADR-006](ADR-006-auth0-identity.md) (Auth0), [2.2 RBAC plan](../../03-phases/phase-2/2.2-rbac-PLAN.md) (D-146…D-149, D-221…D-230).
- Decisions recorded here: D-415…D-418 (`docs/logs/DECISIONS.md`).
- Audience: developers building 2.2-R2…R9 and every module that adds permissions; Ashish.
- Scope: **documentation only.** R1 changes no code, no schema and nothing in the Auth0 tenant.

## Context

Today Auth0 (`infra/auth0/tenant/tenant.yaml`) has three staff roles: `ADMIN` (13 permissions), `MANAGER` (11) and `SALES_EXECUTIVE` (5). SOW §22 names ten roles and eight permission controls (View, Create, Edit, Delete where authorized, Approve, Export, Configure, Report access). The client SRS (§2, §5.1, §6, §11.1) adds hard rules on who may change tariffs, approve refunds and delete records. Several service checks still use role names instead of permissions (`lead-service` `hasRole('ADMIN')`, `MembershipAdminController`, `MeController`), and each service has its own copy of `SecurityConfig`.

On 2026-12-15 Ashish approved nine roles for the target design (D-415). This ADR fixes the model, the roles, what each may and may not do, and when each is created.

## Decision

### 1. Model (unchanged from D-146…D-149, now on Auth0)

- **A role is a bundle of permissions.** Auth0 roles hold `erp-api` permissions. The access token carries them in the `permissions` claim (`token_dialect: access_token_authz`, `enforce_policies: true`) and the role names in `https://goldenhills/roles` (staff-login Action).
- **Code checks permissions, never role names.** `@PreAuthorize("hasAuthority('PERM_x')")` only. An ArchUnit test (D-230, Q-155 approved 2026-11-30) fails the build on any controller method without `@PreAuthorize` or `@PublicEndpoint`, and on any `hasRole(` in production code. The existing role-name checks move to permissions in R2.
- **Permission naming:** `module.action[_qualifier]`, plural module names, existing names kept (2.2 plan §4). A permission is created in Auth0 only when the feature that checks it is built.
- **Scope comes from the token, never from the request:** `property_id` and `departments` claims (D-149), `sub` for "own records". Out-of-scope records answer 404.
- **Permission changes take effect at once:** `perm_version` claim compared by the gateway (D-223).
- **`erp-security` library (built in R2):** JWT validation and the `ROLE_`/`PERM_` converter (moved from access-service), the 401/403 JSON writers, a `Scope` helper (property, departments, sub) and test helpers that build tokens with chosen permissions. All services use it; no service keeps its own copy.
- **Approvals are data, not roles:** `approval_policy` (action → threshold in paise → approver permission, 2.2 plan §7). Thresholds stay placeholders until the client answers (Q-052).

### 2. The roles

**Approval status is two separate things.** "Ashish" = internal approval for the target design (D-415): the development team builds these roles. "Client" = contractual approval still needed: Q-050 for the role list and matrix, CR-002 for roles beyond SOW §22. An internal approval never stands in for the client's.

| Role | Source | Ashish | Client | Created in Auth0 with |
|---|---|---|---|---|
| `ADMIN` | SOW §22 Super Admin | exists | Q-050 | exists |
| `MANAGER` | SOW §22 Resort Manager (GM) | exists | Q-050 | exists; gains permissions per module |
| `SALES_EXECUTIVE` | CR-001 | exists | pending CR-001 (Q-027) | exists |
| `SALES_ADMIN` | CR-001 note, D-221 | approved 2026-11-30 | pending CR-001 (Q-027), accounts Q-154 | **created 2.2-R5** (D-431; dev tenant 2026-12-20) |
| `RECEPTION` | SOW §22 Reception | **approved 2026-12-15** | pending Q-050 | 2.1-A5 |
| `MEMBERSHIP` | SOW §22 Membership | **approved 2026-12-15** | pending Q-050 | **created 2.2-R5** (D-432; the membership module exists since Phase 1) |
| `ACCOUNTS` | SOW §22 Accounts | **approved 2026-12-15** | pending Q-050 | 2.5-B2 |
| `HOUSEKEEPING_SUPERVISOR` | SOW §22 Housekeeping | **approved 2026-12-15** | pending Q-050 | **created 2.3-M5** (D-481; `rooms.read`, `housekeeping.tasks_complete`, `housekeeping.inspect`; tenant deploy waits on Q-217) |
| `SPA_FACILITIES` | SOW §22 Spa/Facilities | **approved 2026-12-15** | pending Q-050 | 2.8-O8 |
| `OWNER` | split of Super Admin | **approved 2026-12-15** | pending CR-002 + Q-050 | 2.9-P6 |
| `RESERVATIONS_MANAGER` | split of Reception | **approved 2026-12-15** | pending CR-002 + Q-050 | 2.1-A3 |
| `HOUSEKEEPER` | split of Housekeeping | **approved 2026-12-15** | pending CR-002 + Q-050 | **created 2.3-M5** (D-481; `housekeeping.tasks_read_own`, `housekeeping.tasks_complete`; tenant deploy waits on Q-217) |
| `MAINTENANCE` | SOW §18 maintenance | **approved 2026-12-15** | pending CR-002 + Q-050 | 2.8-O2 |
| `DINING_MANAGER`, `DINING_STAFF`, `HR`, `MARKETING` | SOW §22, paid add-ons ERP-11/14/12 | **not approved** (optional) | add-on purchase | only if the client buys the add-on |

### 3. Responsibilities and boundaries

Each role gets **only** the permissions listed for it in §5. "Never" lists what the role must not get, even through a custom role or a temporary grant without ADMIN's four-eyes approval (D-224).

| Role | Does | Never |
|---|---|---|
| **ADMIN** (Super Admin; per the SRS the Owner/MDs who approve hold this role, Q-051) | System configuration, employees and roles, audit, the **only role that deletes or archives records** (SRS §11.1), final approver above the GM's limits (SRS §6) | Approve its own request (requester ≠ approver, server-side); skip four-eyes for sensitive grants (D-224) |
| **OWNER** | Read-only oversight: owner dashboard, all reports and exports, audit read, masked guest data | Any operational write (bookings, check-in, payments, refunds, configuration); unmasked ID numbers. The only exceptions are the two already decided: approving a sensitive grant when there is a single ADMIN (D-224) and enabling the break-glass account (D-229) |
| **MANAGER** (GM) | Operations across departments; publishes **tariffs** (SRS §2: GM or Super Admin only); approves discounts, special rates and waivers (SRS §5.1), room reallocation overrides (SRS §5.1), refunds and folio adjustments within the GM limit (SRS §6), cash variances, credit notes, loyalty reversals; room blocks and status overrides | Employee or role management (D-113); tax and security settings; executing refunds (ACCOUNTS does); approving own requests |
| **RECEPTION** (Front Office: FOM, FOE, Reservation Desk Associates, SRS §10) | Guests; reservations create/modify/cancel (SRS §5.1); check-in/out, walk-in, room assignment and transfer; payment collection; own cashier shift; refund and discount **requests**; facility and spa bookings for guests; maintenance requests | Approving or executing refunds, adjustments or discounts (SRS §6: "ZERO authority"); tariffs, inventory, OTA; room blocks; unmasked ID numbers |
| **RESERVATIONS_MANAGER** | Inventory and allotments, OTA channels and mapping, promo codes, reservation reports; **prepares** tariff changes for the GM | Publishing tariffs (SRS §2, Q-215); check-in/out, payments, room status |
| **ACCOUNTS** (Finance Manager, Accountants) | Folios read, invoices, company accounts, payment reconciliation and exports, **executes** approved refunds, prepares credit notes, own cashier shift, night audit / day closing (SRS §6 day-end hand-over), financial reports | Approving refunds, adjustments or credit notes (SRS §6: GM, Owner or Super Admin); reservations write; tariffs; room status; tax settings (SRS §11.1: Accounts Config "No") |
| **HOUSEKEEPING_SUPERVISOR** | Assigns housekeeping tasks, **inspects** rooms (pass/fail), minibar and lost & found register, housekeeping dashboard, maintenance requests | Reservations, folios, payments; blocking rooms (request only) |
| **HOUSEKEEPER** | **Own** tasks and rooms only: start and finish cleaning (Q-214), minibar and lost-item reports, maintenance requests, own housekeeping/maintenance tickets | Other staff's tasks; inspection; guest data beyond room number, guest name and service notes (2.2 plan §6) |
| **MAINTENANCE** (technicians: electrician, plumber …, SRS §10) | **Own** work orders: complete, add notes; maintenance requests; room-block **requests** through a ticket (2.8-O4) | Blocking rooms directly; vendor quote approval; assigning work (supervisor/GM); guest data |
| **MEMBERSHIP** | Member records, membership **verification**, renewals, RFID card administration, membership reports | Loyalty reversals or adjustments (sensitive, GM); reservations write; refunds; RFID device configuration (ADMIN) |
| **SPA_FACILITIES** (Activity Manager, Spa Therapists) | Spa appointments, facility check-in, member verification at the facility, loyalty redemption at the facility, spa health notes (sensitive, 2.8 plan) | Facility and spa catalogue/prices (GM); folio adjustments; refunds |
| **SALES_ADMIN** | Sales Performance, lead assign/reassign, creates Sales Executives only; membership verification **only as fallback** until a MEMBERSHIP user exists | System configuration; other roles |
| **SALES_EXECUTIVE** | Leads (queue, claim, own), Gold Membership registration | unchanged |

### 4. Ownership rules (no overlap, least privilege)

1. **One owner per approval band.** For each money or irreversible action one role requests it, one role approves it in each threshold band, and one role executes it. The server enforces requester ≠ approver, and every step is audited (§6 below).
2. **One owner per execution**, with an optional **declared fallback** listed in §6. A fallback holds the permission too; it is audited the same way and shown as fallback in the role screen (R6).
3. **Operational sharing is allowed only where the workflow needs it, and is listed** (for example: RECEPTION and SPA_FACILITIES both book spa appointments; RECEPTION and MANAGER both check guests in). Sharing never covers an approval, a configuration or a delete.
4. **Delete and archive belong to ADMIN only** (SRS §11.1). Other roles cancel, void or reverse through their own audited actions; nothing is hard-deleted (D-125).
5. **Configuration belongs to ADMIN**, except tariffs, facility/spa catalogue, CMS publish and report schedules, which the GM owns (SRS §2, 2.8, 2.9 plans).
6. **Sensitive permissions** (2.2 plan §4) are held only by the role this ADR names. Any other person needs a temporary grant with a reason, an expiry and four-eyes approval (D-148, D-224).
7. **A role is created in Auth0 with its first module**, holding only that module's permissions, and gains permissions as later modules ship (D-417). An empty role is never created ahead of time.

### 5. Default permissions per role (target; the client confirms, Q-050)

Each role gets permissions only as the unit in brackets builds them. Names follow the 2.2 plan §4 catalogue and the module plans; the three names marked *new* are added to the catalogue by this ADR.

| Role | Default permissions |
|---|---|
| ADMIN | everything below **except** request-type permissions it does not need, plus `rooms.configure`, `settings.*`, `featureflags.manage`, `system.health_read`, `loyalty.configure`, `rfid.devices_manage`, `guests.archive`, `guests.privacy_manage`, `roles.manage`, `grants.manage`, `audit.export`; approver above the GM band for `refunds.approve`, `folios.adjust_approve`, `discounts.approve` |
| OWNER | `dashboard.owner`, `reports.owner`, `reports.financial`, `reports.operational`, `reports.membership`, `reports.export`, `audit.read`, `guests.read` (masked), `reservations.read`, `rooms.read`, `folios.read`, `payments.read`, `employees.read`, `settings.read`; `grants.approve` only for D-224 (2.9-P6, R6) |
| MANAGER | today's 11 + `rates.read`, `rates.manage` (2.1-A3); `reservations.*` incl. `reservations.overbook_override` (default allowance 0, 2.1 plan; SRS §5.1 says no overbooking) (2.1-A5); `discounts.approve`, `rooms.reallocate_approve` *new* (2.4-F3/F5, 2.5-B2); `stays.*` incl. overrides, `rooms.block`, `rooms.status_override` (2.3, 2.4); `refunds.approve` (GM band), `folios.adjust_approve` *new*, `cashier.variance_approve`, `payments.void` approval, credit-note approval, `companies.manage` (2.5); `loyalty.reverse`, `loyalty.adjust`, `rfid.access_logs_read` (2.7); `maintenance.tasks_assign`, `maintenance.vendor_*`, `facilities.manage`, `spa.catalogue_manage` (2.8); `cms.publish`, `reports.schedule_manage`, `reports.operational`, `reports.export` (2.9); `guests.merge`, `promo.manage` (2.6) |
| RECEPTION | `guests.read/create/update`, `guests.identity_verify` (masked), `guests.notes_write`, `guests.communication_log`; `reservations.read/create/update/cancel`, `rates.read` (2.1-A5); `rooms.read`, `rooms.assign`, `rooms.transfer`, `stays.register/checkin/checkout/extend/walkin`, `dashboard.frontdesk`, `reports.frontdesk` (2.4); `folios.read`, `folios.charge_post`, `payments.collect`, `payments.manual_record` (fallback only, 2.5 plan), `cashier.shift_manage` (own), `refunds.request`, discount requests through `folios.discount_apply` with limit 0 (Q-052) (2.5); `members.verify`, `memberships.renew`, `loyalty.redeem` (2.7); `facilities.checkin`, `spa.appointments_manage`, `maintenance.request_create`, `maintenance.tasks_complete` (front-office requests only) (2.8) |
| RESERVATIONS_MANAGER | `reservations.read`, `rates.read`, `rates.propose` *new* (2.1-A3); `inventory.manage` (2.1-A4); `channel.read/manage/retry` (2.1-B5); `promo.manage` (2.6); reservations reports (2.9) |
| ACCOUNTS | `folios.read`, `invoices.create`, `payments.read`, `payments.reconcile`, `payments.export`, `refunds.execute`, `invoices.credit_note` (prepare; MANAGER approves), `cashier.shift_manage` (own), `companies.manage`, `frontoffice.night_audit_run`, `dashboard.finance`, `reports.financial`, `reports.export` (financial scope), `settings.read` (2.5, 2.4-F8, 2.9) |
| HOUSEKEEPING_SUPERVISOR | `rooms.read`, `housekeeping.tasks_read_all` (department), `housekeeping.tasks_assign`, `housekeeping.tasks_complete`, `housekeeping.inspect` (2.3-M5, 2.4-H1/H2); `housekeeping.minibar_report`, `housekeeping.lost_found_manage` (2.4-H3); `dashboard.housekeeping` (2.4-H4); `maintenance.request_create` (2.8) |
| HOUSEKEEPER | `housekeeping.tasks_read_own`, `housekeeping.tasks_complete` (own) (2.3-M5, 2.4-H2); `housekeeping.minibar_report` (2.4-H3); `maintenance.request_create`, `maintenance.tasks_complete` (own housekeeping tickets) (2.8) |
| MAINTENANCE | `maintenance.request_create`, `maintenance.tasks_complete` (own) (2.8-O2/O3) |
| MEMBERSHIP | `memberships.read_all`, `memberships.verify` (R5); `memberships.renew`, `rfid.cards_manage`, `reports.membership` (2.7) |
| SPA_FACILITIES | `facilities.checkin` (2.8-O8); `spa.appointments_manage`, `spa.health_notes_read` (2.8-O10); `members.verify`, `loyalty.redeem` (2.7-L4/L11) |
| SALES_ADMIN | today's ADMIN sales set: `leads.*` oversight, `memberships.read_all`, `memberships.verify` (fallback), `employees.read`, `employees.manage_sales` (R2/R5, D-221) |
| SALES_EXECUTIVE | unchanged: `leads.claim`, `leads.read_assigned`, `leads.read_queue`, `memberships.read_own`, `memberships.register` |

### 6. Separation of duties: who requests, approves and executes

| Action | Requests | Approves | Executes | Source |
|---|---|---|---|---|
| Tariff change | RESERVATIONS_MANAGER (`rates.propose`) | MANAGER (`rates.manage` publishes) | system | SRS §2; Q-215 |
| Discount, special rate, charge waiver | RECEPTION | MANAGER (`discounts.approve`); above the GM limit: ADMIN | system | SRS §5.1; Q-052 |
| Room reallocation override (pre-allocated room given to another guest) | RECEPTION | MANAGER (`rooms.reallocate_approve`) | RECEPTION | SRS §5.1 |
| Refund | RECEPTION (`refunds.request`) | MANAGER up to the GM limit, ADMIN above (`refunds.approve`) | ACCOUNTS (`refunds.execute`) | SRS §6; 2.5-B7; Q-052 |
| Folio / bill adjustment | RECEPTION or ACCOUNTS | MANAGER, ADMIN above the limit (`folios.adjust_approve`) | system | SRS §6 |
| Credit note | ACCOUNTS (`invoices.credit_note`) | MANAGER | system | SRS §6; 2.5 plan |
| Payment void | RECEPTION or ACCOUNTS | MANAGER | system | 2.5 plan |
| Cash shift variance | RECEPTION / ACCOUNTS (shift close) | MANAGER (`cashier.variance_approve`) | — | 2.5 plan; SRS §6 |
| Night audit / day closing | — | — | ACCOUNTS; fallback MANAGER | 2.4 plan; SRS §6 |
| Room block (OOO/OOS) | MAINTENANCE, HOUSEKEEPING_* (ticket) | — | MANAGER (`rooms.block`) | 2.3, 2.8-O4 |
| Room inspection | HOUSEKEEPER (finishes cleaning) | HOUSEKEEPING_SUPERVISOR (`housekeeping.inspect`) | — | 2.3 §4.3 |
| Room status correction | — | — | MANAGER (`rooms.status_override`) | 2.3 §4.3 |
| Loyalty reversal / adjustment | MEMBERSHIP, RECEPTION | MANAGER (ADMIN for adjust above limit) | system | 2.7 plan |
| Membership verification | SALES_EXECUTIVE registers | MEMBERSHIP; fallback SALES_ADMIN | — | D-221 |
| Vendor quote | MAINTENANCE supervisor / MANAGER | MANAGER (`maintenance.vendor_quote_approve`) | — | 2.8 plan |
| Sensitive grant | ADMIN | another ADMIN; single ADMIN → OWNER | — | D-224 |
| Any delete / archive | — | — | ADMIN only | SRS §11.1 |

Note (2026-12-24, 2.2-R6a, D-443): until the OWNER role exists (2.9-P6, CR-002), a sensitive grant with only one usable ADMIN is **refused**, not sent to an owner contact. The server refuses the four-eyes request (409 `NO_SECOND_ADMIN`), so a second ADMIN must exist first. Built for the ADMIN role in R6a: `role_request` kind FOUR_EYES, step-up OTP to ask and to approve, requester ≠ approver (D-444).

### 7. Token size

Measured on 2026-12-15 from `tenant.yaml`: today's largest permission list (ADMIN, 13) is 258 bytes of JSON. If one role held **all 129** names in the catalogue it would be 2,798 bytes (about 3.7 KB once base64url-encoded in the JWT). The default request-header limit is 8 KB in Spring Boot (Netty and Tomcat) and in Caddy, so even the worst case fits. R2 measures a real access token per role and fails a test if any role's token is over 6 KB. If that ever happens, the fallback is module-level permissions plus a lookup (2.2 plan §2).

## Consequences

- Nine roles are part of the build plan. Each module plan's "Permissions" section must use the role names, permissions and owners above. Where an older module plan says otherwise, this ADR wins (D-418 lists the changes).
- Every role beyond SOW §22 stays under CR-002 and every role list under Q-050 until the client answers. If the client rejects a role, its permissions fold back into the SOW role it was split from (OWNER → ADMIN, RESERVATIONS_MANAGER → MANAGER, HOUSEKEEPER → HOUSEKEEPING_SUPERVISOR, MAINTENANCE → MANAGER).
- More roles means more permission tests: R8 adds a missing-permission and a wrong-role test for every endpoint and each role in §5.
- The role-name checks in access-service and lead-service are removed in R2, with no change in behaviour. `SALES_ADMIN` and `MEMBERSHIP` are created in R5, and the accounts that move to them are mapped by Ashish (Q-154).
- Open client points raised by this ADR: Q-214 (housekeepers "view only" in SRS §11.1), Q-215 (tariff proposals by RESERVATIONS_MANAGER), Q-216 (what Reception "approves" in SRS §11.1).

## Alternatives considered

- **Only the SOW §22 roles, no splits:** rejected by Ashish (D-415). An owner with full rights, or a housekeeper seeing every room, breaks least privilege.
- **Roles and permissions in an ERP table instead of Auth0:** rejected earlier (D-146). Auth0 remains the only store of role bundles, so there is no second store that can drift.
- **Create all roles now:** rejected (D-417). An empty role invites ad-hoc grants and can't be tested.
