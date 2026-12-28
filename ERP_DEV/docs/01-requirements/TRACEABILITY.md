# Traceability — requirement → source → design → test

Design and test columns get filled in as increments are built. "TBD" means not built yet.

| REQ | Source | Design | Test |
|---|---|---|---|
| REQ-IAM-001 | BP §2/§18, AB | ADR-002; AUTHENTICATION §1, §9 | Schema check: no password/OTP/token columns ✅; log scans S5/S6: 0 secrets/JWTs ✅; S4/S5 live: passwords typed only on Keycloak pages ✅ |
| REQ-IAM-002 | AB, BP §13 | AUTHENTICATION §4 step 1; api.md §3 | `EmployeeOnboardingTest` (create 201, normalisation, duplicate 409, validation 400, idempotency) ✅; S5 live check 7–8 ✅ |
| REQ-IAM-003 | AB, BP §13 | AUTHENTICATION §4 step 2; KEYCLOAK-SETUP §5.3 | `EmployeeOnboardingTest` (real Keycloak: user + required actions + role) ✅ |
| REQ-IAM-004 | AB, BP §9 | AUTHENTICATION §4 step 3; KEYCLOAK-SETUP §8 | `EmployeeOnboardingTest` (email in Mailpit) ✅; S5 live checks 1–3 (link → set password) ✅ |
| REQ-IAM-005 | AB | AUTHENTICATION §7, §8 | `EmployeeOnboardingTest` (sync → ACTIVE) ✅; S5 live check 5 ✅ |
| REQ-IAM-006 | AB, BP §3 | AUTHENTICATION §5; KEYCLOAK-SETUP §2–5; web `auth.ts` | S1 live checks 2–3 (password grant refused, PKCE enforced) ✅; S4 scripted code+PKCE login: wrong password refused, code replay refused ✅; S5 live lockout ✅ |
| REQ-IAM-007 | AB, BP §3/§11, SOW §25.2 | AUTHENTICATION §5 step 4; api.md §1; access-service `SecurityConfig` | `MeEndpointTest` (no token, expired, other realm, other audience, unknown key → 401) ✅; `GatewayRoutingTest` (no token / wrong audience → 401 before routing) ✅ |
| REQ-IAM-008 | AB, BP §11, SOW §22 | AUTHENTICATION §3; KEYCLOAK-SETUP §6 | CI realm-check (composites, MANAGER without employees.manage) ✅; `EmployeeOnboardingTest.onlyAdminsManageEmployees`, `AccountManagementTest` (roles.assign) ✅; S6 live 3, 12–14 ✅ |
| REQ-IAM-009 | AB | AUTHENTICATION §6; web `auth.ts`/`api.ts` | `api.test.ts` (401 → refresh → sign-in) ✅; S4 live: refresh rotation, end-session logout, password asked again ✅ |
| REQ-IAM-010 | AB, BP §13 | AUTHENTICATION §7 | `AccountManagementTest` (real Keycloak: disable/enable, reason required, sync keeps DISABLED) ✅; `ProvisioningFailureTest` (Keycloak down → 502, nothing changed) ✅; S6 live 4–9 ✅ |
| REQ-IAM-011 | AB | AUTHENTICATION §10 | `ProvisioningFailureTest` F1 (down → 202 → job), F2 (adopt / refuse), F4 (email failed → retry) ✅ |
| REQ-IAM-012 | BP §17, SOW §25.1 | AUTHENTICATION §9, §11; KEYCLOAK-SETUP §7; Flyway V1 trigger | `AuditAppendOnlyTest` (append-only) ✅; `EmployeeOnboardingTest` audit sequence ✅; S5 live audit trail ✅ |
| REQ-IAM-013 | AB | KEYCLOAK-SETUP §10 | `ProvisioningFailureTest` bootstrap (+ no duplicate on restart) ✅; S5 live bootstrap → email → ACTIVE ✅ |
| REQ-IAM-014 | ASSUMED | AUTHENTICATION §7 | `ProvisioningFailureTest` (last admin, self) ✅; S6 live 15 ✅ |
| REQ-LEAD-001 | AB, LP | api.md §2 (inquiry part changed by 2.6a-L0, D-348); `landing-page/src/app/portal-client.ts` | Website typecheck + build ✅; 2026-11-30 live: membership form in Chrome via :8088 → GHR-L-000002 ✅ |
| REQ-LEAD-002 | BP §6/§9/§12.2 | api.md §2 (D-114) | TBD (Inc 2) |
| REQ-LEAD-003 | BP §9, SOW §4 | `InquiryValidator`, `InquiryService` (gap-free `lead_counter`), gateway `InquiryRateLimitFilter`; `V2__inquiry_intake.sql` CHECKs | `PortalInquiryIntakeTest` (types, dates, contact, parallel gap-free references) ✅; `InquiryRateLimitTest` ✅; live curl via Caddy (201/400/429) ✅ |
| REQ-LEAD-004 | BP §5/§9 | ARCHITECTURE §5; api.md §5 | TBD |
| REQ-LEAD-005 | BP §10.1 | api.md §4 | TBD |
| REQ-LEAD-006 | BP §10.4 | api.md §4 | TBD |
| REQ-LEAD-007 | BP §9 | `PortalDtos.InquiryReceipt` / `MyInquiry` (no staff fields); `/me` by token `sub` only | `signedInGuestSeesOnlyTheirOwnInquiries`, `repeatWithin24hJoinsTheOpenLeadAndRevealsNothingStored`, wrong-realm 401 tests ✅ |
| REQ-LEAD-008 | 2.6a D-207 | `LeadType`; `InquiryValidator`; V2 CHECKs per type | `PortalInquiryIntakeTest` (stay, group event, membership, general) ✅ |
| REQ-LEAD-009 | 2.6a D-208 | Gateway `InquiryRateLimitFilter` + `clientIpResolver` (TRUSTED_PROXY_HOPS); honeypot `website`; advisory lock + 24 h duplicate join (`lead_activity`) | `InquiryRateLimitTest`, `InquiryRateLimitFilterTest` (Redis down → 503), honeypot + duplicate tests ✅; live 429 via Caddy ✅ |
| REQ-LEAD-010 | 2.6a §1 #11 | `lead_consent`; website `inquiry-fields.tsx` (placeholder text, Q-203) | `consentIsRequired`, consent row asserted ✅ |
| REQ-LEAD-011 | 2.6a §3.1 | `InquiryAcknowledgement` (after commit, async, `ack_sent_at`) | `stayInquiryIsSaved…Acknowledgement`, `mailFailureNeverLosesTheLead` ✅; live email in Mailpit ✅ |
| REQ-MEM-001 | SOW ERP-05; OD | `V2__gold_membership.sql`; `MembershipService.validate`; api.md §3a | `MembershipTest` (cardNeedsTransactionId, scanQrNeedsAProofImage, amountMustBePositive…, missingCustomerFields…) ✅ |
| REQ-MEM-002 | SOW ERP-05; CS; D-117 | `membership_number_counter` (UPDATE … RETURNING in the registration transaction) | `MembershipTest` (numbersAreConsecutive…, parallelRegistrations…, nextNumberPreview…) ✅ |
| REQ-MEM-003 | Rules §11 | `ProofStorage` (magic bytes, 5 MB, AES-256-GCM, SHA-256); gateway route limit 6 MB | `MembershipTest` (proofIsStoredEncrypted…, proofMustReallyBeAnImage, proofOver5MbIsRejected) ✅; `GatewayRoutingTest` (membershipRegistrationAllowsTheUploadLimitButNotMore) ✅ |
| REQ-MEM-004 | SOW ERP-05; D-118 | `MembershipService.verify/reject`; realm roles `memberships.*` | `MembershipTest` (queueShowsPending…, nobodyVerifiesTheirOwnRegistration, rejectNeedsAReason…, unknownMemberIs404) ✅ |
| REQ-MEM-005 | OD | partial unique indexes `resort_member_*_live` | `MembershipTest` (aRejectedPersonCanRegisterAgain…) ✅ |
| REQ-MEM-006 | Rules §6 | `AuditLog.record(…, "MEMBER", …)` | `MembershipTest` (audit rows checked) ✅ |
| REQ-MEM-007 | Rules §4 | `idempotency_key` | `MembershipTest` (sameIdempotencyKey…) ✅ |
| REQ-MEM-008 | SOW ERP-05; D-119…D-122 | MEMBER-LOGIN.md; extension `gh-member-activation`; realm `gh-guests`; guest-service; `MembershipService.welcome` | `ActivationFlowIT` 5/5 (real Keycloak: email → set password once → code → token; single use; forged links) ✅; `GuestProvisioningTest` 9/9 ✅; `MembershipTest` welcome tests (4) ✅; web resend test ✅; landing `/member/activate` (S6) ✅ build; returning sign-in (D-127…D-130; root cause: silent-check redirect refused, fixed live): `ActivationFlowIT` asserts a persistent session after the link and after a normal sign-in, wrong password refused, LOGIN/UPDATE_PASSWORD/LOGIN_ERROR stored (to run when Docker is up); `GuestProvisioningTest` +3 sign-in record tests (to run); live phone test TBD (S7) |
| REQ-MEM-009 | SOW ERP-05; D-123 | `PortalMembershipController` (api.md §3c); access-service portal security chain; gateway portal chain (D-126) | `MembershipPortalTest` 6/6 (own data only, no payment fields, WhatsApp opt-in, first sign-in, staff token 401, member token on staff path 401) ✅; `GatewayRoutingTest` portal routing + /internal not exposed ✅; landing page S6: `/membership`, `/profile` real data via `guest-session.ts`; build + typecheck ✅; live smoke: themed Keycloak page for guest-web, foreign redirect 400, PKCE required ✅; phone end to end TBD (S7) |
| REQ-MEM-010 | SOW ERP-05 (member registration); Discovery Call [22:56]; D-131 | `IdentityNumbers`; `V3__member_smart_fields.sql` (masked + HMAC, `resort_member_id_live`); `web/src/smartFields.ts`; Memberships form ID proof | `IdentityNumbersTest` 4/4; `MembershipTest` (storesOnlyTheMasked…, aadhaarMustHave12Digits…, aDrivingLicence…, oneIdProofHoldsOneLive…) ✅; web Aadhaar format/typo/mask test ✅ |
| REQ-MEM-011 | SOW ERP-05; D-132 | `MembershipService.validate` (IST, 18 years); DB CHECK `resort_member_form2_complete`; form `max` + age pill | `MembershipTest` (customerMustBe18…, theDatabaseRefusesAnUnder18…) ✅; web age pill / disabled Register ✅ |
| REQ-MEM-012 | SOW ERP-05; D-133 | Structured address (pincode, city, state, country), `IndianStates`, pincode lookup (India Post data, Q-040), mobile/name normalisation, config fee chips | `MembershipTest` (addressNeeds…, mobileAccepts…, namesAreTitleCased) ✅; web pincode auto-fill, mobile, chips, drawer tests ✅ |

## Staff roles (2.2 RBAC, ADR-007)

| REQ | Source | Design | Test |
|---|---|---|---|
| REQ-RBAC-001 | SOW §22 permission controls; SRS §11.1 | ADR-007 §1 (permissions only, `erp-security`, ArchUnit) | ✅ 2.2-R2: `EndpointRulesTest` in access/lead/guest/gateway (rules proven on bad examples in erp-security-test); erp-security `TokenRulesTest`/`AuthoritiesTest`/`SecurityErrorsTest`; `theRoleNameAloneIsNotEnough`, `MeModulesTest`; infra/auth0 `roles.test.mjs`; E2E 6/6 (2026-12-15). 2.2-R4: permission catalogue (`PermissionCatalogTest`), `PermissionRulesTest` in access/guest/lead (catalogue ↔ code, generated denied/allowed per endpoint, D-231), infra/auth0 `catalogue.test.mjs`, web `permissions.test.tsx` + App no-access tests; E2E 6/6 (2026-12-20) |
| REQ-RBAC-014 | SOW §22 department-level control; 2.2-rbac-PLAN §6, §8; D-149, D-226 | 2.2-R3 (D-422…D-425): access_db V8 `property`/`department`/`employee_assignment`; Auth0 `app_metadata.erp_scope`; token claims `property_id`/`departments`; `Scope` in erp-security, out of scope → 404; mover rule | ✅ 2.2-R3: erp-security `ScopeTest`; access `V8MigrationTest`, `AssignmentTest`, `MeEndpointTest` (scope), `OutOfScopeErrorTest` (access/guest/lead), `Auth0AdminTest` (setScope). infra/auth0 `staff-login.test.mjs` (scope claims; deployed to dev tenant 2026-12-17, drift clean); web `Employees.test.tsx` (Departments); E2E 6/6 incl. department on create (2026-12-17); live check by Ashish 2026-12-17 (/me scope, department change) |
| REQ-RBAC-015 | D-222 (assignable-roles table, supervisors request, ADMIN approves); SOW §22 role assignment | 2.2-R6a (D-441, D-442, D-444, D-447): access_db V10 `role_assignment_rule`, `role_request`; `RoleAssignmentPolicy`, `RoleRequestService`; web Role requests tab, staff page | ✅ 2.2-R6a: access `V10MigrationTest`, `RoleAssignmentPolicyTest`, `RoleRulesTest`, `RoleRequestTest`, `AssignmentTest`; web `Access.test.tsx`, `Employees.test.tsx`; fix 2.2-R6a-F1 (Q-219): access `IdentityConsistencyTest`, `IdentityRepairTest`, `V11MigrationTest`; live check by Ashish pending |
| REQ-RBAC-016 | D-224 (four-eyes for sensitive grants); ADR-007 §6 | 2.2-R6a (D-440, D-443, D-445, D-446): sensitive permissions in the catalogue, `RoleBundles`; FOUR_EYES requests with step-up OTP on both sides | ✅ access `RoleRequestTest`, erp-security `PermissionCatalogTest`, `RoleBundlesTest`, infra/auth0 `catalogue.test.mjs`; browser `e2e/tests/four-eyes.spec.ts` written, not yet passed (needs the second E2E Admin and Q-217/Q-218); live check pending |
| REQ-RBAC-017 | D-148 (temporary per-person grants with reason and expiry, audited); D-224, D-416, ADR-007 §4 rule 6; SOW §22, §25.2 | 2.2-R6b (D-453…D-456): permission `grants.manage`; access_db V12 `temporary_grant`; `GrantService`, `GrantController`; Auth0 user-level permissions; repair job extended. Expiry job, deactivation and web: slices 3–4 | 🟡 access `TemporaryGrantTest`, `V12MigrationTest`, `Auth0AdminTest`, `PermissionRulesTest`; erp-security `PermissionCatalogTest`, `RoleBundlesTest`; infra/auth0 `roles.test`, `catalogue.test` |
| REQ-RBAC-002 | SOW §22 Super Admin; SRS §11.1 (delete only Owner/MD) | ADR-007 §3, §4 rule 4: ADMIN | exists; delete-only-ADMIN tests TBD (2.2-R8) |
| REQ-RBAC-003 | SOW §22 Resort Manager; SRS §2, §5.1, §6 | ADR-007 §3, §6: MANAGER approvals | TBD (per module, 2.2-R8) |
| REQ-RBAC-004 | SOW §22 Reception; SRS §5.1, §6 | ADR-007: RECEPTION | TBD (2.1-A5) |
| REQ-RBAC-005 | SOW §22 Membership | ADR-007: MEMBERSHIP; 2.2-R5 D-432: Auth0 role with `memberships.read_all`, `memberships.verify`; access_db V9; mover rule MEMBERSHIP → {MEMBERSHIP} | ✅ 2.2-R5: infra/auth0 `roles.test.mjs`, `staff-login.test.mjs`; access `MeModulesTest`, `SalesAdminTest`, `V9MigrationTest`; web `Employees.test.tsx` (role picker); live check by Ashish passed 2026-12-22 |
| REQ-RBAC-006 | SOW §22 Accounts; SRS §6 | ADR-007: ACCOUNTS | TBD (2.5-B2) |
| REQ-RBAC-007 | SOW §22 Housekeeping; SRS §11.1 | ADR-007: HOUSEKEEPING_SUPERVISOR | TBD (2.3-M5) |
| REQ-RBAC-008 | SOW §22 Spa/Facilities | ADR-007: SPA_FACILITIES | TBD (2.8-O8) |
| REQ-RBAC-009 | CR-002 (pending, Q-050) | ADR-007: OWNER | TBD (2.9-P6) |
| REQ-RBAC-010 | CR-002 (pending, Q-050); SRS §2 | ADR-007: RESERVATIONS_MANAGER | TBD (2.1-A3) |
| REQ-RBAC-011 | CR-002 (pending, Q-050); SRS §11.1 | ADR-007: HOUSEKEEPER | TBD (2.3-M5) |
| REQ-RBAC-012 | CR-002 (pending, Q-050); SOW §18 | ADR-007: MAINTENANCE | TBD (2.8-O2) |
| REQ-RBAC-013 | CR-001 note (pending, Q-027); D-221 | ADR-007: SALES_ADMIN; its permissions `leads.report`, `memberships.report` exist since 2.2-R2 (ADMIN for now, D-420) | Sales Performance on permissions ✅ (2.2-R2, live check by Ashish 2026-12-15); role ✅ 2.2-R5 (D-431, D-433): `employees.manage_sales` limited to Sales Executives (access `SalesAdminTest`, generated `PermissionRulesTest` with `hasAnyAuthority`, web `Employees.test.tsx`); instant permission changes D-434 (access `PermChangeMarkerTest`, gateway `StaffBlocklistFilterTest`/`StaffBlocklistTest`); live check by Ashish passed 2026-12-22 |

## Platform (ADR-008…010)

| REQ | Source | Design | Test |
|---|---|---|---|
| REQ-PLAT-001 | ADR-004 §A, §B.5; D-212 (Kafka from the start); SOW ERP-02/03/07/09 need events between services | ADR-008: outbox + relay + idempotent consumers + `.dlq`; `services/erp-events`; Kafka 4.4.0 in `infra/docker-compose.yml` | ✅ 2.1-A1: `EventsIntegrationTest` (12: commit/rollback, order, SKIP LOCKED, Kafka down, duplicate, DLQ, envelope, cleanup, runner); payload schema checks with 2.3-M2 (Q-220) |
| REQ-PLAT-002 | D-232 (one pms-service) | ADR-009: port 8096, `pms_db`, schema per module, ArchUnit module rules | pms-service `ModuleRulesTest` (good/bad fixtures), `PmsSkeletonTest`, `EndpointRulesTest` ✅ (2.3-M2) |
| REQ-PLAT-003 | D-158, D-159, D-253, D-255; SOW ERP-07 | ADR-010: port 8095, Money/TaxEngine, adapter contracts, settlement line, OpenPDF | TBD (2.5-B2 onwards) |

## Rooms (room master, 2.3-M2)

| REQ | Source | Design | Test |
|---|---|---|---|
| REQ-ROOM-001 | SOW ERP-02 "Multiple room categories", ERP-03; D-152; D-464 | Room categories, types, zones, features, rooms in pms `rooms` schema; no deletes, archive/restore with reason; numbers unique for ever ignoring case | `RoomSetupTest` ✅ |
| REQ-ROOM-002 | Ashish 2026-12-26 (voice); D-463 | Guided first-time setup: template or scratch, 4 steps, range/count/list with live preview, draft in the browser, one all-or-nothing save with Idempotency-Key; then the Rooms page | `RoomSetupTest`, web `numbers.test.ts`, `Rooms.test.tsx` ✅; E2E `rooms.spec.ts` (skipped under Q-217) |
| REQ-ROOM-003 | D-239, D-464 | Archive guard: in-use types, zones, features, categories refused; `RoomUsageCheck` beans for rooms | `RoomSetupTest` ✅ |
| REQ-ROOM-004 | ADR-008 §5; Q-220 / D-466 | `RoomTypeCapacityChanged` v1 on `rooms.events` through the outbox, JSON Schema | `RoomSetupTest`, `EventSchemaTest` ✅ |
| REQ-ROOM-005 | D-465 | `rooms.read` (ADMIN, MANAGER), `rooms.configure` (ADMIN), menu module `rooms` | pms `PermissionRulesTest` (generated), `PermissionCatalogTest`, `MeModulesTest`, Auth0 config tests ✅; tenant deploy waits for Q-217 |
| REQ-ROOM-006 | D-464; plan §3.8 | Dev seed `PMS_DEV_SEED=true`: D-152 mix, 36 made-up numbers, empty database only | `DevSeedTest` ✅ |
| REQ-ROOM-007 | SOW ERP-03 Front Office (room status), ERP-04 Housekeeping; D-467, D-468 | Three-part room status and derived code (READY, VC, VD, OC, OD, OOS, OOO); rooms start VACANT·DIRTY; `V3__room_status.sql` | `RoomStatusTest` (48 combinations) ✅ |
| REQ-ROOM-008 | D-467, D-469, D-470, D-471 | Housekeeping change table as data (`StatusRules`), per permission, inspection setting, reasons, audited override; `POST /rooms/{id}/status`, `allowedChanges` | `StatusRulesTest` ✅, `RoomStatusApiTest` ✅, pms `PermissionRulesTest` (generated) ✅, web `Rooms.test.tsx` (status menu, reason, stale tap) ✅ |
| REQ-ROOM-009 | D-467 | Append-only status history (trigger), `statusVersion` with 409 STALE, status summary; web status column, filter and history in the edit drawer | `RoomStatusApiTest` ✅, web `Rooms.test.tsx` ✅ |
| REQ-ROOM-010 | D-467; ADR-008 | Events `RoomStatusChanged`, `RoomReady`, `CleaningRequired` v1 with JSON Schemas | `EventSchemaTest` ✅ |
| REQ-ROOM-011 | D-467 | `RoomsApi.checkIn/checkOut` (READY or GM override, idempotent by stay; check-out → DIRTY + CleaningRequired); occupied room can't be archived | `RoomsApiTest` ✅ |
| REQ-ROOM-012 | D-469, D-471 | Permissions `housekeeping.tasks_complete`, `housekeeping.inspect`, `rooms.status_update`, `rooms.status_override` (ADMIN, MANAGER) in catalogue, bundles, tenant.yaml | `PermissionCatalogTest`, `RoleBundlesTest`, `MeModulesTest`, `PermissionsEndpointTest`, Auth0 config ✅ |
| REQ-ROOM-013 | SOW §19 "Live room status", §20 Maintenance; discovery call (out-of-order/maintenance); D-472 | Room blocks OOO/OOS: dates both included, states, overlap refused, occupied-today refused, extend/release/cancel with a reason; archive guard; `V4__room_blocks.sql`, `/api/v1/room-blocks`; web Block form, Blocks tab, drawer list | `BlockRulesTest` ✅, `RoomBlocksApiTest` ✅, web `Rooms.test.tsx` ✅ |
| REQ-ROOM-014 | D-474, D-476 | Block job: starts and ends blocks on their dates, catches up, one run at a time; room back IN_SERVICE·DIRTY with `CleaningRequired(AFTER_BLOCK)` | `BlockJobTest` ✅ |
| REQ-ROOM-015 | D-473; ADR-009 §3 | Stock hook `RoomBlockListener` inside the block transaction (refusal undoes the block); `RoomsApi.openOutOfOrderBlocks` for 2.1-A4's seed | `BlockListenerTest` ✅ |
| REQ-ROOM-016 | ADR-008; D-472 | Events `RoomBlocked`, `RoomUnblocked` v1 with JSON Schemas | `EventSchemaTest` ✅ |
| REQ-ROOM-017 | D-476; ADR-007 §6 | Permission `rooms.block` (ADMIN, MANAGER) in catalogue, bundles, tenant.yaml; gateway route `/api/v1/room-blocks/**` | `PermissionCatalogTest`, `RoleBundlesTest`, `MeModulesTest`, `PermissionsEndpointTest`, pms `PermissionRulesTest`, `GatewayRoutingTest`, Auth0 config ✅ |
| REQ-ROOM-018 | SOW §19 "Live room status", "Room readiness updates"; D-478, D-482 | Room board API: counts + tiles (zone order, filters, since, blocked until, next block, the caller's allowed changes); web Board tab, a Manager's landing page | `BoardApiTest`, web `Board.test.tsx`, `App.test.tsx` ✅ |
| REQ-ROOM-019 | D-233, D-479 | Live board: server-sent events after commit, per-subscriber permissions, ends with the token, 5 per user, ping; gateway passes it unbuffered; the web reads it with fetch, 15-s poll as fallback | `BoardStreamTest`, `GatewayRoutingTest`, web `live.test.ts`, `Board.test.tsx` ✅; E2E `housekeeping.spec.ts` (waiting on Q-217) |
| REQ-ROOM-020 | D-240 | Room drawer: status actions, history, block counts (last 30/90 days, upcoming) | `BoardApiTest`, web `Board.test.tsx` ✅ |
| REQ-ROOM-021 | D-475, D-478 | Blocks calendar: 14 days, a bar per block, its actions on click | web `Rooms.test.tsx` ✅ |
| REQ-HK-001 | SOW §19 "Supervisor monitoring", workflow "inspection/ready"; D-469 | Inspection queue: vacant clean rooms oldest first with who cleaned; Pass, or Fail with a reason | `BoardApiTest`, web `Housekeeping.test.tsx` ✅; E2E `housekeeping.spec.ts` (waiting on Q-217) |
| REQ-HK-002 | SOW §19 "Cleaning progress tracking"; ADR-007 §3; D-480, D-481 | Housekeeper phone list (no guest data), permission `housekeeping.tasks_read_own`; a housekeeper can start/finish only | `BoardApiTest`, `PermissionCatalogTest`, `PermissionRulesTest`, `MeModulesTest`, web `Housekeeping.test.tsx`, `App.test.tsx` ✅; E2E `housekeeping.spec.ts` (waiting on Q-217) |
| REQ-HK-003 | SOW §22 Housekeeping; ADR-007 §2, §5; D-481 | Roles HOUSEKEEPING_SUPERVISOR and HOUSEKEEPER: given by `roles.assign` only, main department Housekeeping, invite names the role, OTP remembered 7 days | `HousekeepingRolesTest`, `V13MigrationTest`, `RoleBundlesTest`, `roles.test.mjs`, `staff-login.test.mjs`, web `roles.test.ts` ✅ |
