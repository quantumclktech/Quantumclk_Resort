# Sign-in security: what is tested, and where

Every check in the [2.0 plan §11](../../03-phases/phase-2/2.0-identity-auth0-PLAN.md) maps to the automated test that proves it, a manual result, or the unit that will cover it. Keep this table current: a new security rule isn't done until it has a row here (D-406).

How to run them:
- Java services: `cd ERP_DEV/services && ./mvnw -pl <service> -am clean verify` (with the shared `erp-security` library, 2.2-R2). Docker must be running (Testcontainers). Stop a running copy of the service by its port first (LESSONS L-9).
- Auth0 tenant config and Actions: `cd ERP_DEV/infra/auth0 && npm test`.
- Browser end to end (dev tenant, needs internet and the `E2E_*` values in `ERP_DEV/.env`): `cd ERP_DEV/e2e && npm run e2e` (2.0-I9a, D-402).

Legend: ✅ automated test · 🟡 gap, added in 2.0-I9a · 🌐 browser E2E (I9a) · ⏳ later unit (I9b, after I6b/I7/I8b)

## 1. Tokens
| Check | Status | Test |
|---|---|---|
| No token → 401 | ✅ | gateway `GatewayRoutingTest.noTokenIs401AtTheGatewayAndNeverReachesTheService`; access `MeEndpointTest.noTokenIs401WithErrorBody`; lead `SalesLeadSecurityTest.noTokenIs401` |
| Expired token → 401 | ✅ | gateway `GatewayRoutingTest.expiredTokenIs401AtTheGateway`; access `MeEndpointTest.expiredTokenIs401` |
| Other issuer / unknown signing key → 401 | ✅ | gateway `tokenFromAnotherIssuerIs401AtTheGateway`, `tokenSignedWithAnUnknownKeyIs401AtTheGateway`; access `tokenFromAnotherIssuerIs401`, `tokenSignedWithUnknownKeyIs401`; lead `aTokenFromAnotherIssuerOrKeyIsRefused` |
| Wrong audience → 401 | ✅ | gateway `wrongAudienceIs401`; access `tokenForAnotherAudienceIs401` |
| erp-api token got by the website app → 401 (`azp`) | ✅ | gateway + access `erpApiTokenObtainedByTheWebsiteAppIs401`; lead `anErpApiTokenObtainedByTheWebsiteIsRefused`; guest `auth0AppsAreToldApartByAzp` |
| Guest token on a staff path, and the reverse → 401 | ✅ | lead `aGuestTokenCannotReachTheSalesApi`, `aGuestApiTokenObtainedByTheErpIsRefusedOnThePortal`, `aStaffOrBrokenTokenOnTheIntakeIs401`; access `MembershipPortalTest.staffTokensAndMissingTokensAreRefused`; guest `portalMeNeedsAWebsiteToken` |
| guest-service internal paths not reachable from outside | ✅ | gateway `guestServiceInternalPathsAreNotExposed`; guest `internalNeedsAStaffServiceTokenWithGuestsProvision` |

## 2. Roles and permissions
| Check | Status | Test |
|---|---|---|
| Roles/permissions from the token; `/me` modules match | ✅ | access `MeEndpointTest.validTokenReturnsProfileRolesPermissionsAndModules`, `aSalesExecutiveSeesOnlyMemberships`; lead `auth0RolesAndPermissionsAreMapped` |
| Missing permission → 403 | ✅ | lead `managerAndSalesExecutiveAreForbidden`; access `EmployeeOnboardingTest.onlyAdminsManageEmployees` |
| Roles put into the token by the staff-login Action; no ERP role → no sign-in | ✅ | infra/auth0 `staff-login.test.mjs` |
| Permission decides, not the role name (ADMIN without the permission → 403) | ✅ | lead `SalesLeadSecurityTest.theRoleNameAloneIsNotEnough`; access `MembershipTest` (summary, ADMIN without `memberships.report`); access `MeModulesTest` (menus from permissions, real bundles); web `App.test.tsx` "Sales Performance follows the leads.report permission" (2.2-R2, D-420) |
| Every endpoint has `@PreAuthorize` or `@PublicEndpoint`; no `hasRole`/`hasAnyRole` in annotations or filter chains | ✅ | `EndpointRulesTest` in access, lead, guest, gateway (rules: erp-security-test `EndpointRules`, proven on bad examples in its own `EndpointRulesTest`) (2.2-R2, D-230, D-421) |
| Every `PERM_` code in a service's code is in the permission catalogue, ENFORCED and listed for that service; every code the catalogue says a service enforces is used there | ✅ | `PermissionRulesTest.codeMatchesTheCatalogue` in access, guest, lead (rules: erp-security-test `PermissionRules.endpointsMatchCatalogue`, proven on bad examples: typo, unknown, RESERVED, other service, unused ENFORCED code) (2.2-R4, D-427) |
| Every guarded endpoint refuses a caller holding every other permission and lets a caller with only its permission past the check (generated, through the Spring security proxy) | ✅ | `PermissionRulesTest.everyGuardedEndpointRefusesAndAllows` in access (24 endpoints × 2), guest (2 × 2), lead (3 × 2) (rules: erp-security-test `PermissionRules.generatedChecks`; catches method security switched off) (2.2-R4, D-231) |
| `erp-api` scopes in tenant.yaml equal the catalogue codes; roles bundle only catalogue codes; machine-only `guests.provision` in no role, only a client grant | ✅ | infra/auth0 `catalogue.test.mjs` (2.2-R4) |
| Web: menu entries only for modules the catalogue defines (label + icon each); a link to a missing module says "no access"; no modules → "no ERP screens yet"; 403 → "You don't have permission to do this." | ✅ | web `App.test.tsx` (catalogue modules, no-access, no-modules), `permissions.test.tsx`, `api.test.ts` 403 (2.2-R4, D-430) |
| A Sales Admin (`employees.manage_sales`) creates and manages Sales Executives only (403 for any other target or role, nothing changes); changes no roles or departments; ADMIN gives Sales Executive / Sales Admin / Membership only with `roles.assign`; role changes stay inside the main department; ADMIN/MANAGER never given from the ERP | ✅ | access `SalesAdminTest` (6), `V9MigrationTest`; generated `hasAnyAuthority` checks in access `PermissionRulesTest` (2.2-R5, D-433) |
| Every role permission exists on erp-api; Sales Performance permissions ADMIN-only; no role's permission list over 4 KB | ✅ | infra/auth0 `roles.test.mjs` (ADR-007 §7, D-420) |
| Sensitive permissions are exactly `employees.manage` and `roles.assign`; ADMIN is the only sensitive role (four-eyes applies to it); `roles.request` is MANAGER-only | ✅ | infra/auth0 `catalogue.test.mjs`, `roles.test.mjs`; erp-security `PermissionCatalogTest` (2.2-R6a, D-440, D-441) |
| `grants.manage` is sensitive and ADMIN-only; the sensitive set is `employees.manage`, `roles.assign`, `grants.manage` and ADMIN stays the only sensitive role; RESERVED until the grant endpoints exist | ✅ | infra/auth0 `catalogue.test.mjs`, `roles.test.mjs`; erp-security `PermissionCatalogTest`, `RoleBundlesTest`; access-service `PermissionsEndpointTest` (2.2-R6b slice 1, D-453) |
| Temporary grants: only ENFORCED/MENU permissions, only ones the giver holds, never one the role gives, never to yourself, ACTIVE employees only, one open per permission, 1 h…max; `grants.manage` + fresh OTP; a sensitive permission waits for a second Admin (requester can't approve; refused with one Admin); revoke removes in Auth0 first and keeps the grant ACTIVE if Auth0 refuses; an Auth0 failure when giving changes nothing; a failed undo is repaired to exactly the ACTIVE grants | ✅ | access-service `TemporaryGrantTest`, `V12MigrationTest`, `Auth0AdminTest`, generated `PermissionRulesTest` (2.2-R6b slice 2, D-453…D-455) |
| Temporary grants end on time: the expiry job removes due grants from Auth0 (then EXPIRED), keeps one Auth0 refuses ACTIVE and retries, skips rows another instance holds; deactivation revokes ACTIVE grants and cancels waiting ones, and completes with a repair record when Auth0 refuses; the Permissions screen counts temporary holders | ✅ | access-service `GrantExpiryTest` (2.2-R6b slice 3, D-456) |
| The assignable-roles table decides create, role change and department change: ADMIN never given directly (409 APPROVAL_REQUIRED, nothing changed), MANAGER given by `roles.assign`, a Sales Admin still Sales Executives only, a role change without `roles.assign` refused, an inactive row takes the right away, a sensitive role is never reached through any other permission's row; requester ≠ approver and one pending request per employee enforced by the database | ✅ | access-service `RoleAssignmentPolicyTest`, `RoleRulesTest`, `V10MigrationTest`; infra/auth0 `catalogue.test.mjs` (role-bundles.json = tenant.yaml); erp-security `RoleBundlesTest` (2.2-R6a, D-442, D-444, D-446, D-447) |
| Role requests: a Manager asks, an Admin approves (role changed in Auth0, sessions ended, change marker written, audited); the requester can't approve their own (409); giving ADMIN needs a second Admin and a fresh OTP to ask and to approve, and is refused with a single Admin (nothing stored); a Manager can't approve or reject; one open request per employee; a request for a deactivated or changed employee isn't applied; reject needs a reason; only the requester cancels; requests expire after 7 days; an Auth0 failure leaves the role unchanged and the request retryable | ✅ | access-service `RoleRequestTest` (13) + generated allowed/403 pairs for the five endpoints (2.2-R6a slice 3; D-222, D-224, D-443, D-444) |
| No half-applied Auth0 change (Q-219): sessions end before a role, scope or OTP change and Deactivate blocks first; a refused logout leaves the role unchanged in Auth0 (also on approval); a role change that stops halfway or a scope copy that fails puts the earlier changes back; Deactivate completes when only the logout is refused (audited `sessionsEnded: false`) | ✅ | access `IdentityConsistencyTest` (2.2-R6a-F1, D-448, D-450) |
| When the undo fails or the service stops halfway, an `identity_repair` row is kept and the sync job sets Auth0's job role and scope back to access_db (never the blocked flag), skips rows under 1 minute and employees held by an action, keeps the row if Auth0 refuses, finishes when only the logout is refused, audits `IDENTITY_REPAIRED` once; V11 has no foreign key so writing the row never waits for the employee lock | ✅ | access `IdentityRepairTest`, `V11MigrationTest` (2.2-R6a-F1, D-449, D-452) |
| In the browser: an Administrator asks for a Manager to become Administrator and is offered no Approve button on their own request; a second Administrator approves; the Manager's next click asks them to sign in again, and they return with the Administrator menu | ⏳ written | `e2e/tests/four-eyes.spec.ts` (2.2-R6a, D-445); not yet run: needs the second E2E Admin, and Auth0 refuses session revocation on the current plan (Q-217, Q-218) |
| Scope read only from the token; missing or malformed claims = empty scope; out of scope → `OutOfScopeException` (2.2-R3) | ✅ | erp-security `ScopeTest`; access `MeEndpointTest.scopeIsEchoedFromTheTokenNotTheDatabase`, `aTokenWithoutScopeClaimsGivesAnEmptyScope` |
| Out of scope answers like not found (404, same body), never 403 | ✅ | `OutOfScopeErrorTest` in access, guest, lead (2.2-R3) |
| Department change: step-up OTP, reason, `employees.manage`; role part needs `roles.assign`, Sales Executive only; no own ADMIN removal; mover rule removes the old role; scope pushed and sessions ended; Auth0 down changes nothing | ✅ | access `AssignmentTest.*` (2.2-R3, D-425) |
| Scope claims put in the token by the staff-login Action from `erp_scope` (access + ID token, also on refresh); none and sign-in allowed when absent or malformed; never for website logins; 9 departments < 200 B | ✅ | infra/auth0 `staff-login.test.mjs` (2.2-R3) |
| Scope copied to Auth0 `app_metadata.erp_scope` (codes only); sync job pushes changed scopes once, retries after an outage | ✅ | access `Auth0AdminTest.scopeIsCopiedToAppMetadataOnlyAsCodes`, `AssignmentTest.theSyncJobPushesChangedScopesOnceAndRetriesAfterAnOutage` |
| Drift check flags a manual dashboard edit | ✅ | `npm run drift` in infra/auth0 (live; dev tenant: no drift 2026-12-11, 2026-12-22); logic in `tenant-rules.test.mjs` "drift: …" |
| Daily drift check runs with a read-only app: client credentials only, `read:` Management API scopes only, no `read:client_keys` / `read:connections_options`, in no connection; `--read-only-client` refuses import/export and skips only connection options (2.2-R5, D-435, D-438) | ✅ | infra/auth0 `drift-client.test.mjs`; live `npm run drift -- --read-only-client` no drift 2026-12-22; GitHub `auth0-drift.yml` runs once it is on `main` |

## 3. Staff lifecycle
| Check | Status | Test |
|---|---|---|
| Create → invite email → set password → sign in | ✅ 🌐 | access `EmployeeOnboardingTest.adminOnboardsAnEmployeeEndToEnd`; e2e `staff.spec.ts` steps 2–3 |
| Admin creates an employee with an extra department and the roster shows it (2.2-R3) | ✅ 🌐 | e2e `staff.spec.ts` step 2 ("Sales (main) · Membership"); web `Employees.test.tsx` "Departments (2.2-R3)" |
| Deactivate blocks in Auth0, ends sessions, writes the gateway blocklist | ✅ | access `AccountManagementTest.deactivateBlocksInTheIdentityProviderEndsSessionsAndReactivateRestores`; `Auth0AdminTest.deactivationBlocksMarksDisabledAndEndsSessions` |
| Blocklisted employee refused at once at the gateway | ✅ | gateway `StaffBlocklistTest.aBlocklistedEmployeeIsRefusedAtOnceAndOthersPass` |
| Role change, department change and Reset OTP write the permission-change marker; a Redis failure doesn't undo the change (2.2-R5, D-434) | ✅ | access `PermChangeMarkerTest.*` |
| A token older than the marker is refused (401 `PERMISSIONS_CHANGED`); newer or same second passes; blocklist wins; unreadable marker refused; Redis down 503 | ✅ | gateway `StaffBlocklistFilterTest.*`, `StaffBlocklistTest.aTokenOlderThanAPermissionChangeIsRefusedAndANewerOnePasses` (real Redis) |
| Deactivate → the very next API call is 401 (whole chain, real Redis) | ✅ 🌐 | e2e `staff.spec.ts` "after Deactivate the open session is refused…" (a fresh sign-in is refused too) |
| Disabled employee can't sign in even if the Auth0 block was missed | ✅ | infra/auth0 `staff-login.test.mjs` |
| Last ADMIN can't be deactivated or demoted; no self-deactivation | ✅ | access `ProvisioningFailureTest.theLastActiveAdminCannotBeDeactivatedOrDemoted`, `anAdminCannotDeactivateThemselves` |
| Statuses INVITED → PASSWORD_SET → ACTIVE, INVITE_EXPIRED after 72 h | ✅ | access `DeriveStatusTest.*`, `AccountManagementTest.inviteStatusFollowsTheLinkAndExpiresAfter72Hours` |
| Edit with a stale version is refused (409; built as version-in-body, D-391, not If-Match/412) | ✅ | access `AccountManagementTest.editIsRefusedForStaleVersionsDuplicatesBadInputAndNonAdmins` |
| Audit is append-only | ✅ | access `AuditAppendOnlyTest.insertWorksUpdateDeleteAndTruncateAreRefused` |

## 4. Members (website)
| Check | Status | Test |
|---|---|---|
| Activated member gets a phone account + welcome email | ✅ | guest `GuestProvisioningTest.newMemberGetsAPhoneAccountAndTheWelcomeEmail` |
| Member sees only their own membership | ✅ | access `MembershipPortalTest.anotherMembersTokenNeverSeesThisMembership` |
| WhatsApp code: dev mock only on the dev tenant; real sender fails loudly | ✅ | infra/auth0 `phone-sender.test.mjs` |
| Real WhatsApp code; wrong/expired/reused code refused | ⏳ I9b | needs the client's WhatsApp sender (Q-202) |

## 5. Google
| Check | Status | Test |
|---|---|---|
| Google with a verified email equal to one member → linked, not duplicated; unverified → never linked | ✅ | infra/auth0 `guest-login.test.mjs`; guest `googleLinkedToAMemberFindsTheMembersRow` |
| Staff ERP has no Google; website refuses the staff connection | ✅ | infra/auth0 `connections.test.mjs`, `staff-login.test.mjs` "the staff app only accepts the staff connection" |
| Google sign-in in a real browser | ⏳ I9b | needs the resort's Google keys on the production tenant |

## 6. Tenant security settings
| Check | Status | Test |
|---|---|---|
| No password or implicit grant (browser apps: code + refresh only, no secret; services: client credentials only) | ✅ | infra/auth0 `tenant-rules.test.mjs`; `npm run deploy` refuses a file that breaks it |
| Callback / logout / origin lists: https or local http only, no wildcards (D-143) | ✅ | same |
| Brute-force protection on for staff and guest connections; staff self sign-up off | ✅ | same |
| No secrets in the repo | ✅ | CI `secret-scan` (gitleaks) |
| Invite email names the role and holds no password or OTP | ✅ | access `InviteMailerTest.theInviteNamesTheRoleAndHoldsNoPasswordOrCode` |

## 7. Staff OTP (2.0 §2A)
| Check | Status | Test |
|---|---|---|
| ADMIN OTP on every login; MANAGER / SALES_EXECUTIVE 7-day remember; strictest role wins | ✅ 🌐 | infra/auth0 `staff-login.test.mjs`; e2e Admin sign-in asks for the code every run |
| First sign-in asks for authenticator enrolment; recovery code shown once | ✅ 🌐 | e2e `staff.spec.ts` "the link sets the password once…" |
| Risky action without a fresh OTP → 401 `step_up_required`; the OTP time comes from `https://goldenhills/mfa_time` (Auth0 keeps amr/auth_time out of access tokens, Q-211, D-409) | ✅ 🌐 | access `StepUpTest.*` (incl. `theStandardAmrAndAuthTimeAloneAreNotEnough`), `AccountManagementTest.riskyActionsNeedAnOtpFromTheLastFiveMinutes`; infra/auth0 `staff-login.test.mjs` (mfa_time: ADMIN, step-up, remembered browser, refresh); e2e Reset OTP + Deactivate pass live |
| Reset OTP removes the factors and asks again | ✅ 🌐 | access `resetOtpRemovesTheEnrolmentsEndsSessionsAndIsAudited`, `resetOtpNeedsAReasonStepUpAdminAndNotYourself`; e2e "Reset OTP signs the person out…" (new setup key differs) |
| Invite link works once | ✅ 🌐 | e2e: a second visit after setting the password offers no form. **After a resend, an earlier unused link:** not tested; Auth0 may keep it valid until used or 72 h (open, see Q-212) |
| Sales Executive on WhatsApp OTP | ⏳ I6b | today TOTP for all staff (D-366) |

## 8. Failures and limits
| Check | Status | Test |
|---|---|---|
| Redis down → 503 on signed-in staff paths (fail closed) | ✅ | gateway `StaffBlocklistFilterTest.redisDownIs503ForSignedInStaff`, `InquiryRateLimitFilterTest.redisDownRefusesTheInquiryWith503` |
| Rate limits | ✅ | gateway `RateLimitTest`, `InquiryRateLimitTest` |
| Auth0 down → 503 / job retried; nothing half-stored | ✅ | access `ProvisioningFailureTest.f1…`, `identityProviderDownOnDeactivateChangesNothing`; guest `auth0DownIs503AndNothingIsStored` |
| Auth0 refuses a call (403) → 502, not 500 | ✅ | access `Auth0AdminTest.aMissingGrantIsUnavailableNotAServerError` (Q-210, D-405) |
| All tests pass without internet | ✅ | CI jobs (no tenant access) |

## 9. Later (I9b)
§11 #7 migration rehearsal on staging, custom login domain and auth emails (Q-091, Q-093), and the E2E suite against staging.
