# API Contracts — Phase 1

- Status: **Proposed. Waiting for Ashish's review.** Each service will publish an OpenAPI 3 document (springdoc) that must match this file. If code and this file disagree, it is a bug, and the fix updates both.
- Every call goes through `api-gateway` at `http://localhost:8082` (dev).

## 1. Common rules

- JSON, UTF-8. Dates `YYYY-MM-DD`; timestamps ISO-8601 UTC (`2026-11-15T05:30:00Z`); IDs are UUIDs.
- Staff endpoints need `Authorization: Bearer <access token>` ([AUTHENTICATION §5](identity/AUTHENTICATION.md)). **From 2.0-I2 (branch `feature/2.0-auth0`, D-368): Auth0 tokens** ([ADR-006](adr/ADR-006-auth0-identity.md)): issuer `https://<tenant>/`, aud `erp-api` (staff) or `guest-api` (website), **`azp` must be an allowed app** (staff ERP for `erp-api`, website for `guest-api`, access-service's machine app for guest-service `/internal`; D-369); job roles in `https://goldenhills/roles` → `ROLE_x`, permissions in `permissions` → `PERM_x`. A deactivated employee's id on the gateway blocklist (`erp:blocklist:<user id>` in Redis) is refused at once.
- `X-Correlation-Id` is optional on requests; the gateway generates one if it's missing, and it is always echoed back.
- `Idempotency-Key` (UUID) is **required** on create operations marked ⓘ. The same key with the same body returns the first response; the same key with a different body → 422.
- Lists: `?page=0&size=20&sort=createdAt,desc`, with `size` at most 100. The response is `{ "items": [...], "page": 0, "size": 20, "total": 57 }`.
- Error body (every service, every status ≥ 400):

```json
{ "code": "FORBIDDEN", "message": "You do not have permission to do this.", "status": 403,
  "correlationId": "4f3c…", "timestamp": "2026-11-15T05:30:00Z", "fields": { "email": "must be a valid email" } }
```

| Status | `code` | When |
|---|---|---|
| 400 | `VALIDATION_FAILED` | Bad input; `fields` lists the problems |
| 401 | `AUTH_REQUIRED` | No, expired, wrong-issuer, wrong-audience or wrong-app (`azp`) token |
| 401 | `ACCOUNT_DISABLED` | Gateway: the employee was deactivated (blocklist; 2.0-I2) |
| 401 | `PERMISSIONS_CHANGED` | Gateway: the token was issued before a role change, department change or Reset OTP for this person; sign in again (2.2-R5, D-434) |
| 401 | `STEP_UP_REQUIRED` | Risky action without an OTP from the last 5 minutes (D-191; applied in 2.0-I4) |
| 503 | `SERVICE_UNAVAILABLE` | Gateway: the blocklist / permission-change check or a fail-closed rate limit can't reach Redis |
| 403 | `FORBIDDEN` | Valid token, missing permission |
| 404 | `NOT_FOUND` | Missing **or out of the caller's scope** (existence not revealed) |
| 409 | `CONFLICT` | Duplicate, optimistic-lock clash, lead already claimed, invalid transition |
| 422 | `IDEMPOTENCY_MISMATCH` | Same Idempotency-Key, different body |
| 429 | `RATE_LIMITED` | Gateway limit |
| 502 | `UPSTREAM_FAILED` | The identity system (Auth0) or another dependency failed; nothing was changed |

## 2. Public portal contract — FROZEN (used by the unchanged landing page)

Source of truth: `landing-page/src/app/portal-client.ts`, base `NEXT_PUBLIC_LEAD_API_URL`, default `http://localhost:8082/api/v1/portal`. **Field names and shapes must not change.** Contract tests pin them (increment 2). The landing page reads `message` from error bodies.

| Method & path | Auth | Request | Response 2xx |
|---|---|---|---|
| `POST /api/v1/portal/auth/register` | none | `{ name, email, phone, password }` | `{ guestId, name, email, phone, token }` |
| `POST /api/v1/portal/auth/login` | none | `{ email, password }` | `{ guestId, name, email, phone, token }` |
| `POST /api/v1/portal/inquiries` | none, or a valid `Bearer <gh-guests token>` | see §2.1 | `201 InquiryReceipt` |
| `GET /api/v1/portal/inquiries/me` | `Bearer <gh-guests token>` | — | `MyInquiry[]` |

### 2.1 Inquiries (lead-service, built in 2.6a-L0 on 2026-11-30; D-348)

**The inquiry part of this contract was changed on purpose** by the approved 2.6a plan (types D-207, consent, no staff data for guests); every website form was updated in the same change. The old `InquiryResponse` (with `priority`, `claimedBy`, `slaDeadline` …) is gone.

Request: `{ type, name, email, phone, checkinDate, checkoutDate, roomCategory, guestCount, eventType, notes, consent, website }`
- `type`: `STAY` (default when missing) · `GROUP_EVENT` · `MEMBERSHIP` · `GENERAL`. Required besides name, email, phone (7–15 digits), `consent: true`:

| type | also required | ignored |
|---|---|---|
| STAY | `checkinDate` (not before today, Asia/Kolkata), `checkoutDate` (> check-in), `roomCategory`, `guestCount` 1–100 | `eventType` |
| GROUP_EVENT | `checkinDate` (event date), `guestCount` 1–2000, `eventType`; `checkoutDate` optional (≥ start) | `roomCategory` |
| MEMBERSHIP | — | dates, room, guests, event |
| GENERAL | `notes` | dates, room, guests, event |

- Dates are `yyyy-MM-dd`; `notes` ≤ 2000 characters.
- `website` is a **honeypot** (hidden on the forms): if filled, the reply is a normal-looking 201 but nothing is stored.
- **Same guest within 24 h** (same email in any case, or the same last 10 phone digits) with an open lead (NEW / IN_PROGRESS): no new lead; the submission is added to that lead as a `DUPLICATE_SUBMISSION` activity and the reply carries **that lead's reference**.

`InquiryReceipt` = `{ publicReference, type, status: "NEW", name, email, phone, checkinDate, checkoutDate, roomCategory, guestCount, eventType, notes, createdAt }`: the reference plus **what was just sent**, never the stored lead (anyone can type anyone's email address). References: `GHR-L-000001`, gap-free.

`MyInquiry` = `{ id, publicReference, type, status, checkinDate, checkoutDate, roomCategory, guestCount, eventType, notes, createdAt }`: only inquiries created while signed in with that account (token `sub`); a repeat submission never links an older anonymous lead to an account.

Errors (shared `ApiError` shape): `400 VALIDATION_FAILED` with `fields: { <field>: <message for the guest> }`; `401 AUTH_REQUIRED` for a staff/expired/broken token (also on the POST); gateway `429 RATE_LIMITED` (default 5 POSTs per visitor IP per 10 min, `INQUIRY_RATE_LIMIT` / `INQUIRY_RATE_WINDOW`); gateway `503 SERVICE_UNAVAILABLE` when the limiter's Redis is down (fails closed). The website shows the 400 messages and, for anything else, the desk phone number.

After the lead is saved, the guest gets an acknowledgement email with the reference (async, after commit; a mail failure never loses the lead; `lead.ack_sent_at` records success).

**Superseded** (D-119, then 2.0-I6a): guests sign in on Auth0 with a WhatsApp code or Google; these endpoints are not served. Historical note: **decided (Q-003, D-114, 2026-11-15):** these two endpoints are served by `guest-service`, which passes them through to the Keycloak realm **`gh-guests`**:
- `register` → Admin API creates the user (email verification per Q-007) and the guest profile is linked by `keycloak_sub`;
- `login` → token request with the password grant on a dedicated confidential client `guest-portal` (the only client in either realm with that grant enabled);
- `token` in the response is the Keycloak access token.

The ERP never stores or logs the password. Moving the landing page to a Keycloak redirect (PKCE) is a later improvement. The Blueprint's guest paths (`/api/v1/guests/me`, `/api/v1/leads/me`) can be added beside this contract later; they don't replace it.

Gateway routes: `/api/v1/portal/auth/**` → guest-service, `/api/v1/portal/inquiries/**` → lead-service. Both have rate limits (Blueprint §9: anonymous submissions are rate-limited more strictly). The visitor IP for anonymous limits is read from `X-Forwarded-For` at `TRUSTED_PROXY_HOPS` from the right (default 2: tunnel → Caddy); without it every visitor behind the proxy would share one bucket.

## 3. Staff — access-service (increment 1)

| Method & path | Permission | Purpose |
|---|---|---|
| `GET /api/v1/me` | any authenticated employee | Own profile + roles + permissions + permitted modules (from the permission catalogue's menu rules, 2.2-R4; `[]` when none) + `scope: { property, departments[] }` read from the token's `https://goldenhills/property_id` / `…/departments` claims (2.2-R3; `{ property: null, departments: [] }` when the token has none) |
| `GET /api/v1/admin/employees?status=&role=&q=` | `employees.read` | List with live account status |
| `GET /api/v1/admin/employees/{id}` | `employees.read` | Detail. Every employee response (list, detail, create and each action) carries `property` (code) and `departments` (codes, primary first) from access_db (2.2-R3) |
| `GET /api/v1/admin/permissions` | `roles.assign` | `[{ code, module, control, label, description, sensitive, status, holders }]`: every staff permission in the catalogue (machine-only ones left out) with the roles that bundle it, from `erp/role-bundles.json` (2.2-R6a, D-446). For the read-only Permissions screen. Each row also has `temporaryHolders`: people holding it through an ACTIVE temporary grant (2.2-R6b) |
| `GET /api/v1/admin/role-rules` | `employees.read` | `[{ giverPermission, targetRole, mode, sensitive }]`: active rows of the assignable-roles table (2.2-R6a, D-442/D-447). `mode` GIVE = applied at once, REQUEST = an Admin decides (slice 3); `sensitive` = only through four-eyes (D-440). The web uses it to offer roles; the server decides again on every change |
| `POST /api/v1/admin/employees/{id}/role-requests` | `roles.request` or `roles.assign` | Ask for a role (2.2-R6a, D-222/D-224): `{ toRole, reason }` (reason 10–500 characters, else 400) → `201` with the request (`status: PENDING`, `kind` REQUEST from a Manager or FOUR_EYES for the sensitive ADMIN role, `expiresAt` = +7 days). FOUR_EYES **needs an OTP from the last 5 min** (401 `STEP_UP_REQUIRED`) and another usable Admin (409 `NO_SECOND_ADMIN`, D-443). 403 `ROLE_NOT_ALLOWED` (the table gives the caller no way to it); 409 `NO_APPROVAL_NEEDED` (the caller can give it directly), `OWN_ACCOUNT`, `NO_CHANGE`, `EMPLOYEE_NOT_ACTIVE`, `ROLE_NOT_ALLOWED_IN_DEPARTMENT` (department moves stay with an Admin), `REQUEST_PENDING` (one open request per employee, D-444); unknown employee 404. Audit `ROLE_REQUEST_CREATED` |
| `GET /api/v1/admin/role-requests?status=` | `roles.request` or `roles.assign` | Newest first, at most 200: `[{ id, employeeId, employeeName, username, fromRole, toRole, kind, reason, status, requestedBy, requestedByName, requestedAt, decidedBy, decidedByName, decidedAt, decisionReason, expiresAt }]`. `roles.assign` sees all, otherwise only the caller's own. Status PENDING, APPROVED, REJECTED, CANCELLED, EXPIRED or FAILED |
| `POST /api/v1/admin/role-requests/{id}/approve` | `roles.assign` | **Needs an OTP from the last 5 min.** Never your own request (409 `OWN_REQUEST`); open requests only (PENDING or FAILED, else 409 `NOT_PENDING`); the employee must still have `fromRole` and not be deactivated (409 `EMPLOYEE_CHANGED`). Applies the change like `PUT …/role` (Auth0 first, sessions ended, next call refused, audit `EMPLOYEE_ROLE_CHANGED` + `ROLE_REQUEST_APPROVED`). Auth0 down → 502, role unchanged, request `FAILED` (approve again to retry) |
| `POST /api/v1/admin/role-requests/{id}/reject` | `roles.assign` | `{ reason }` required (400); never your own (409 `OWN_REQUEST`); audit `ROLE_REQUEST_REJECTED` |
| `POST /api/v1/admin/role-requests/{id}/cancel` | `roles.request` or `roles.assign` | The requester only (403 otherwise); audit `ROLE_REQUEST_CANCELLED`. Requests still PENDING after 7 days become `EXPIRED` (hourly job, and before every decision; audit `ROLE_REQUEST_EXPIRED`) |
| `POST /api/v1/admin/employees/{id}/grants` | `grants.manage` | Temporary access (2.2-R6b, D-453…D-455). `{ permission, hours (1…168, ERP_GRANTS_MAX_DURATION), reason (10–500) }`. **Needs an OTP from the last 5 min.** A sensitive permission → `201 { status: "PENDING", kind: "FOUR_EYES" }` for another Admin; otherwise `201 { status: "ACTIVE", kind: "DIRECT", startsAt, expiresAt }`, added in Auth0 as a user-level permission, the person's current token refused at its next call. 400 `NOT_GRANTABLE` (RESERVED, machine-only or unknown) / `TOO_LONG`; 403 `NOT_YOURS_TO_GIVE` (the giver lacks it); 409 `OWN_ACCOUNT`, `ALREADY_HELD` (the job role gives it), `EMPLOYEE_NOT_ACTIVE`, `GRANT_OPEN`, `NO_SECOND_ADMIN` (D-443); 502 when Auth0 refuses (nothing changed). Audit `GRANT_CREATED`, `GRANT_ACTIVATED` |
| `GET /api/v1/admin/grants?status=` | `grants.manage` | Every grant, newest first, at most 200: `[{ id, employeeId, employeeName, username, permission, permissionLabel, sensitive, kind, durationHours, reason, status, requestedBy, requestedByName, requestedAt, decidedBy, decidedByName, decidedAt, decisionReason, startsAt, expiresAt, endedAt, endedByName, endReason }]`. Status PENDING, ACTIVE, FAILED, REJECTED, CANCELLED, EXPIRED, REVOKED |
| `GET /api/v1/admin/employees/{id}/grants` | `employees.read` | The same rows for one employee (staff page) |
| `POST /api/v1/admin/grants/{id}/approve` | `grants.manage` | **Needs an OTP from the last 5 min.** A PENDING or FAILED four-eyes grant; never your own request (409 `OWN_REQUEST`) or one for yourself (409 `OWN_ACCOUNT`); you must hold the permission (403 `NOT_YOURS_TO_GIVE`). → `ACTIVE`, the time counts from now. 409 `EMPLOYEE_CHANGED` / `NOT_PENDING`; 502: the grant becomes `FAILED` and can be approved again. Audit `GRANT_APPROVED`, `GRANT_ACTIVATED` (or `GRANT_FAILED`) |
| `POST /api/v1/admin/grants/{id}/reject` | `grants.manage` | `{ reason }` required (400); never your own (409 `OWN_REQUEST`); audit `GRANT_REJECTED` |
| `POST /api/v1/admin/grants/{id}/cancel` | `grants.manage` | The requester only (403 otherwise); audit `GRANT_CANCELLED`. Four-eyes grants still undecided after 7 days become `EXPIRED` (hourly and before each list or decision; audit `GRANT_EXPIRED`) |
| `POST /api/v1/admin/grants/{id}/revoke` | `grants.manage` | **Needs an OTP from the last 5 min.** `{ reason }` required. An ACTIVE grant (409 `NOT_ACTIVE` otherwise): removed in Auth0 first, then the change marker, then the person's sessions end (best effort; audit `sessionsEnded`). 502 when Auth0 refuses the removal: the grant stays ACTIVE. Audit `GRANT_REVOKED`. Also: the expiry job (every minute) ends due grants the same way (`GRANT_EXPIRED`, actor SYSTEM_SYNC); deactivating an employee revokes their ACTIVE grants and cancels waiting ones |
| `GET /api/v1/admin/departments` | `employees.read` | `[{ code, name }]`: active departments of the caller's property, by name (for the employee form; 2.2-R3) |
| `POST /api/v1/admin/employees` ⓘ | `employees.manage` or `employees.manage_sales` | Create + provision in Auth0 + send invite → `201 {…, status:"INVITED"}` or `202 {…, status:"PENDING_PROVISIONING"}`. `jobRole` is optional (default `SALES_EXECUTIVE`). Which roles a caller may create follows the assignable-roles table (`GET /api/v1/admin/role-rules`, 2.2-R6a, D-442/D-447): with `roles.assign` also `MANAGER`, `SALES_ADMIN` or `MEMBERSHIP` (default main department ADMIN / SALES / MEMBERSHIP); `ADMIN` → 409 `APPROVAL_REQUIRED` (sensitive role, created only through four-eyes, D-440); without `roles.assign` anything but `SALES_EXECUTIVE` → 403. With only `employees.manage_sales` (Sales Admin) anything but `SALES_EXECUTIVE` → 403 `SALES_EXECUTIVES_ONLY` "You can manage Sales Executives only." (2.2-R5, D-433). `pan` is required: normalised (upper case, no spaces/hyphens), must be an individual's PAN (`[A-Z]{3}P[A-Z][0-9]{4}[A-Z]`) else 400 `fields.pan`; a PAN already used → 409 "An employee with this PAN already exists.". Responses carry only `panMasked` (`XXXXXX234F`) (D-139). 2.2-R3: optional `primaryDepartment` (code; default `SALES` for a Sales Executive) and `departments` (extra codes); unknown, inactive, another property's, or a main department the role can't have → 400 `fields.primaryDepartment` / `fields.departments`. The property is the creating admin's (token claim; during rollout their own assignment or the only active property). The scope is copied to Auth0 `app_metadata.erp_scope` |
| `PATCH /api/v1/admin/employees/{id}` | `employees.manage` or `employees.manage_sales` (Sales Executives only, else 403 `SALES_EXECUTIVES_ONLY`; the same for status, reset-otp, resend-invite and retry-provisioning, 2.2-R5) | Edit (2.0-I4b, D-391): `{ version, firstName?, lastName?, mobile?, whatsappOptIn?, pan? }`, only the fields that change; `version` from the last read (stale → 409). Email and username can't be changed (ignored if sent). A name change is copied to the Auth0 user. Duplicate mobile/PAN → 409; bad PAN → 400 `fields.pan`. Audit `EMPLOYEE_UPDATED` with before/after of the changed fields (PAN only masked) |
| `POST /api/v1/admin/employees/{id}/reset-otp` | `employees.manage` or `employees.manage_sales` | Lost phone (2.0-I4b, D-392): `{ reason }` required (400). Removes the employee's Auth0 MFA enrolments and ends their sessions; they enrol a new authenticator app at the next sign-in. Not on yourself (409). **Needs an OTP from the last 5 min** (401 `STEP_UP_REQUIRED`). Audit `EMPLOYEE_OTP_RESET` |
| `PUT /api/v1/admin/employees/{id}/role` | `roles.assign` | `{ role, reason }`; any role the assignable-roles table lets the caller GIVE (2.2-R6a, D-442: `MANAGER`, `SALES_ADMIN`, `MEMBERSHIP`, `SALES_EXECUTIVE`); a role it doesn't → 403 `ROLE_NOT_ALLOWED`; `ADMIN` → 409 `APPROVAL_REQUIRED` (four-eyes, D-440; lowering an Admin needs none). The role must fit the employee's main department (SALES: Sales Executive or Sales Admin; MEMBERSHIP: Membership), else 409 `ROLE_NOT_ALLOWED_IN_DEPARTMENT`: use the assignment endpoint to move department and role together. **Needs an OTP from the last 5 min** (401 `STEP_UP_REQUIRED`, 2.0-I4) |
| `PUT /api/v1/admin/employees/{id}/assignment` | `employees.manage` (+ `roles.assign` when the role changes) | Change departments (2.2-R3, mover rule D-226/D-425): `{ primaryDepartment, departments?, role?, reason }` replaces the whole set. **Needs an OTP from the last 5 min** (401 `STEP_UP_REQUIRED`). Reason required (400). Main department with no job role yet (e.g. HOUSEKEEPING until 2.3/2.4) → 409 `NO_ROLE_FOR_DEPARTMENT`; the current role not allowed there and no `role` → 409 `ROLE_REQUIRED`; `role` not allowed there → 409 `ROLE_NOT_ALLOWED_IN_DEPARTMENT`; `role` the assignable-roles table doesn't let the caller give → 403 `ROLE_NOT_ALLOWED`, `ADMIN` → 409 `APPROVAL_REQUIRED` (2.2-R6a, D-442); SALES allows Sales Executive and Sales Admin, MEMBERSHIP allows Membership (2.2-R5); own or last ADMIN role → 409. Allowed pairs today: ADMIN dept → ADMIN, MANAGER; SALES dept → SALES_EXECUTIVE, SALES_ADMIN; MEMBERSHIP dept → MEMBERSHIP. Auth0 first (role swap, `erp_scope`, sessions ended), then the rows; Auth0 down → 502, nothing changed. Same set again → 200, no change. Audit `EMPLOYEE_ASSIGNMENT_CHANGED` (+ `EMPLOYEE_ROLE_CHANGED`). Employee of another property → 404 |
| `PATCH /api/v1/admin/employees/{id}/status` | `employees.manage` | `{ active: false|true, reason }` → block/unblock in the identity provider, revoke sessions, gateway blocklist (2.0-I4). **Needs an OTP from the last 5 min** (401 `STEP_UP_REQUIRED`, D-191) |
| `POST /api/v1/admin/employees/{id}/resend-invite` | `employees.manage` | A new 72 h set-password link by email (3 per hour); allowed while `INVITED`, `INVITE_EXPIRED` or `INVITE_EMAIL_FAILED` |
| `POST /api/v1/admin/employees/{id}/retry-provisioning` | `employees.manage` | Retry failed Auth0 provisioning steps |
| `GET /api/v1/admin/audit?entityId=&actorId=&from=&to=` | `audit.read` | Account audit trail |

Create request:

```json
{ "firstName": "Rahul", "lastName": "Sharma", "email": "rahul.sharma@example.com",
  "username": "rahul.sharma", "mobile": "+919876543210", "jobRole": "SALES_EXECUTIVE",
  "whatsappOptIn": false }
```

`whatsappOptIn` is optional (default `false`). Response (`EmployeeView`): `{ id, firstName, lastName, email, username, mobile, jobRole, whatsappOptIn, status, statusReason, identityLinked, createdAt, updatedAt, version }`. Email and username are stored lowercase; spaces and dashes are removed from the mobile. Duplicate email/username/mobile → 409 with the field named in `message`.

(Example values are illustrative, not client data. Extra fields such as staff code and joining date: Q-017.)

Account changes return the updated `EmployeeView`. Errors: 400 without a reason; 409 for the guards (self, last admin, not set up yet, row busy); 429 after 3 resends in an hour; 502 `UPSTREAM_FAILED` if the identity system (Auth0) is down (nothing changed, D-395) or the email failed (status kept as `INVITE_EMAIL_FAILED`). For a role or department change whose earlier Auth0 change couldn't be put back, the 502 message says "Nothing was changed in the ERP; the sign-in system is being set back automatically. Try again later." and the sync job repairs it (2.2-R6a-F1, D-449). Deactivate answers 200 even when Auth0 refuses to end the sessions (the account is blocked; the audit says so, D-450).

Account `status` (2.0 §2A, D-393): `PENDING_PROVISIONING` → `INVITED` (setup link sent, valid 72 h) → `PASSWORD_SET` (link used, not signed in yet) → `ACTIVE` (signed in once, OTP app enrolled). `INVITE_EXPIRED`: still `INVITED` 72 h after the last link; Resend gives a new one. `INVITE_EMAIL_FAILED`: the email couldn't be sent. `DISABLED`: deactivated. The 5-minute sync job reads these from Auth0.

Audit response: page of `{ id, occurredAt, actorId, actor, actorIp, action, entityType, entityId, before, after, reason, correlationId, outcome }`, newest first; `size` at most 200.

## 3a. Staff — Loyalty Membership in access-service (SOW ERP-05; D-116…D-118)

Module guide: [04-modules/membership.md](../04-modules/membership.md).

| Method & path | Permission | Purpose |
|---|---|---|
| `GET /api/v1/sales/memberships/next-number` | `memberships.register` | `{ membershipId: "GRH-LM-0101", provisional: true }`: preview only; the real number is given on save |
| `POST /api/v1/sales/memberships` ⓘ | `memberships.register` | `multipart/form-data` registration → `201 MemberView` (`status: PENDING_VERIFICATION`). Needs `Idempotency-Key`. Since V3 also `idType` (`AADHAAR`/`DRIVING_LICENCE`), `idNumber`, `pincode`, `city`, `state`, `country` (default India); `mobile` must be an Indian mobile. 400 `fields.*` for: under 18 (`dob`: "Customer must be at least 18 years old"), Aadhaar length/first digit/checksum or licence format (`idNumber`), pincode, city, state, country. 409 `ID_ALREADY_REGISTERED` when a pending/active membership has the same ID. `MemberView` adds `idType`, `idNumberMasked` (never the full number), `pincode`, `city`, `state`, `country` (null for members registered before V3) |
| `GET /api/v1/sales/memberships?page=&size=` | `memberships.read_own` | The caller's own registrations, newest first |
| `GET /api/v1/sales/memberships/{id}` | `memberships.read_own` | Own registration; anyone else's → 404 |
| `GET /api/v1/sales/memberships/{id}/proof` | `memberships.read_own` | Own payment screenshot (image bytes) |
| `GET /api/v1/admin/memberships?status=&q=&page=&size=` | `memberships.read_all` | All registrations; `status` one of `PENDING_VERIFICATION, ACTIVE, REJECTED`; `q` matches ID, name, email or mobile; response adds `pendingCount` |
| `GET /api/v1/admin/memberships/{id}` | `memberships.read_all` | Detail |
| `GET /api/v1/admin/memberships/{id}/proof` | `memberships.read_all` | Payment screenshot |
| `POST /api/v1/admin/memberships/{id}/verify` | `memberships.verify` | → `ACTIVE`, `validFrom` = now, `validUntil` = now + 12 months; payment `VERIFIED` |
| `POST /api/v1/admin/memberships/{id}/reject` | `memberships.verify` | `{ reason }` (required) → `REJECTED`; payment `REJECTED` with the reason |
| `POST /api/v1/admin/memberships/{id}/resend-welcome` | `memberships.verify` | Active members only (else 409 `NOT_ACTIVE`): a new welcome email and one-time link; creates the customer account first if that failed at verification. Returns `MemberView` with the new `accountStatus` |

Permissions per role (Auth0 RBAC roles on the `erp-api` API, `infra/auth0/tenant/tenant.yaml`): SALES_EXECUTIVE `register`, `read_own`; MANAGER and ADMIN all four. `/api/v1/me` lists the `memberships` module when the caller has `register` or `read_all`.

Registration form fields: `firstName`, `lastName`, `dob` (YYYY-MM-DD, in the past), `mobile` (`+91 98765 43210`; a bare 10-digit Indian mobile gets +91), `email`, `address` (≤ 500), `paymentType` (`CASH` | `CARD` | `SCAN_QR`), `amount` (rupees, > 0, at most 2 decimals, e.g. `25000` or `25000.50`), `transactionId` (required for `CARD`; the UPI UTR for `SCAN_QR` is optional), and the file part `proof` (JPEG/PNG/WebP, ≤ 5 MB; required for `SCAN_QR`). Example values are illustrative.

`MemberView`: `{ id, membershipId, firstName, lastName, dob, mobile, email, address, tier: "GOLD", status, enrolledBy: { employeeId, name, username }, decidedBy, decidedAt, validFrom, validUntil, accountStatus, createdAt, payment: { type, amount: "25000.00", currency: "INR", transactionId, proof: { fileName, contentType, sizeBytes, sha256 } | null, status, rejectionReason, verifiedBy, decidedAt } }`. Money is a string with two decimals, never a float.

Errors: 400 `VALIDATION_FAILED` with `fields`; 403 `NO_EMPLOYEE_RECORD` (signed in but no ERP employee row), 403 `SELF_VERIFICATION`; 404 `NOT_FOUND`; 409 `MEMBER_EXISTS` (live membership with that email or mobile), `NOT_PENDING`, `IDEMPOTENCY_KEY_REUSED`, `SERIES_EXHAUSTED`; 413 `PAYLOAD_TOO_LARGE` (screenshot > 5 MB; the gateway allows 6 MB on this route only); 503 `PROOF_STORAGE_NOT_CONFIGURED` (`MEMBERSHIP_PROOF_KEY` missing). Proof downloads are `inline`, `Cache-Control: no-store, private`, `X-Content-Type-Options: nosniff`.

After **verify**, access-service calls guest-service (below) to create the customer's account and send the welcome email. The outcome is in `accountStatus`: `NOT_PROVISIONED` | `INVITE_SENT` | `INVITE_FAILED` | `ACTIVE`. A failure there never undoes the verification ([MEMBER-LOGIN.md](identity/MEMBER-LOGIN.md)).

## 3c. Member portal: own Loyalty Membership (access-service; S4, REQ-MEM-009)

| Method & path | Token | Purpose |
|---|---|---|
| `GET /api/v1/portal/membership/me` | signed-in member (Auth0, aud `guest-api`, azp = website app) | `{ membershipId, firstName, lastName, tier: "GOLD", status, validFrom, validUntil, enrolledBy: { name, username, mobile } }` for the member whose guest id is the token's `https://goldenhills/guest_id` claim (set by the guest-login Action from the id guest-service stored, D-378; not the Auth0 `sub`). No claim → 404. `mobile` is null unless the executive opted in to WhatsApp (Q-035). No payment, screenshot or internal ids. 404 `NO_MEMBERSHIP` for a signed-in guest without a membership. The first call sets `accountStatus = ACTIVE` (audited once as `MEMBER_PORTAL_FIRST_SIGN_IN`) |

Staff tokens on `/api/v1/portal/**` → 401; member tokens on staff paths → 401. At the gateway, `/api/v1/portal/**` has its own security chain that does **not** read bearer tokens; the owning service validates them (D-126).

## 3b. guest-service (:8092; D-119…D-122; Auth0 since 2.0-I6a, D-378…D-385)

| Method & path | Caller / token | Purpose |
|---|---|---|
| `POST /internal/guests/provision` | access-service machine app (Auth0, aud `erp-api`, azp = `AUTH0_ACCESS_SVC_CLIENT_ID`, permission `guests.provision`) | `{ email, firstName, lastName, mobile, membershipId: "GRH-LM-0101", validUntil?: "16 Nov 2027", requestedBy? }` (**mobile required** since 2.0-I6a: members sign in with a WhatsApp code to it; 400 without a country code) → find the Auth0 account in connection `sms` by mobile or create it (no password), store `guest_id`/`member_email`/`membership_id` in its `app_metadata`, send the welcome email (D-379) → `{ guestUserId, welcomeSent, message }`. Repeatable for the same mobile (same account, same id). An email already held by another guest row does not stop it (D-385). 503 `IDENTITY_UNAVAILABLE` when Auth0 can't be reached or refuses (nothing stored) |
| `POST /internal/guests/{guestUserId}/resend` | same | `{ validUntil?, requestedBy? }` → the welcome email again → same result shape (`welcomeSent: false` for an account that is not a member); 404 for an unknown account |
| `GET /api/v1/portal/me` | signed-in guest (Auth0, aud `guest-api`, azp = website app) | `{ guestId, email, firstName, lastName, emailVerified, mobile, source: "MEMBERSHIP" or "SELF_REGISTERED", status }`; own profile only. Reads the guest-login Action's claims (`https://goldenhills/guest_id`, `…/email`, `…/email_verified`, `…/phone`, `…/given_name`, `…/family_name`, `…/sid`). Keeps guest_db up to date (D-128): finds the row by Auth0 user id, or on a member's first sign-in by the `guest_id` claim; creates a row for a website sign-up (email optional, D-384); counts each Auth0 session (`sid`) once as a sign-in with audit `GUEST_SIGNED_IN`. 403 `ACCOUNT_DISABLED` when the account is disabled |

`/internal/**` is not routed by the gateway. A token from another app (azp) or the wrong API gets 401; a machine token without `guests.provision` gets 403.

## 4. Staff — lead-service (increment 2)

| Method & path | Permission | Scope rule |
|---|---|---|
| `GET /api/v1/sales/leads?view=queue` | `leads.read_queue` | Unclaimed leads |
| `GET /api/v1/sales/leads?view=mine` | `leads.read_assigned` | Claimed by or assigned to the caller |
| `GET /api/v1/sales/leads?view=team` | `leads.read_team` | All |
| `GET /api/v1/sales/leads/{id}` | one of the above | 404 if out of scope |
| `POST /api/v1/sales/leads/{id}/claim` | `leads.claim` | Atomic conditional update; a second claimant gets 409 |
| `GET /api/v1/sales/dashboard/summary` | `leads.read_queue` | Counts for the caller's scope |

**Built now (D-137), Sales Admin (`ADMIN` realm role) only; any other role → 403:**

| Method & path | Result |
|---|---|
| `GET /api/v1/sales/leads/summary?from=&to=` | `{ executives: [{ username, attendedCount, inProgressCount, convertedCount, lostCount, conversionRate (0..1), avgFirstResponseMinutes \| null }], unclaimedCount, from, to }`. Counts leads by `created_at` in `[from, to)` (ISO-8601 with offset; both optional = all time). "Attended" = claimed by that executive; response time = `claimed_at − created_at` |
| `GET /api/v1/sales/leads?assignedTo=&status=&from=&to=` | Lead list (newest first), claimed by or assigned to `assignedTo` when given |
| `GET /api/v1/sales/leads/{id}` | One lead, 404 if unknown |
| access-service `GET /api/v1/admin/memberships/summary?from=&to=` (role `ADMIN` + `memberships.read_all`) | D-140: `{ executives: [{ employeeId, username, name, enrolledCount, activeCount, pendingCount, rejectedCount, verifiedAmount }], enrolledCount, activeCount, pendingCount, verifiedAmount, from, to }` for registrations created in `[from, to)`; amounts are two-decimal strings, verified payments only |
| access-service `GET /api/v1/admin/memberships?enrolledBy=&from=&to=` (`memberships.read_all`) | Existing list, new optional filters: enrolling executive's username and registration period |

The executive's identity always comes from the token's `sub`, **never from the request body** (Blueprint §12.3). Endpoints for assign/reassign, status, activities, follow-ups and conversion requests come with their later increment, using the Blueprint §12.3 paths.

## 4a. Staff — pms-service rooms (2.3-M2; D-463…D-465)

All under the gateway, staff token only. Read = `rooms.read` (ADMIN, MANAGER); every change = `rooms.configure` (ADMIN). Errors use the §1 shape; `fields` names the exact item, e.g. `types[0].maxOccupancy` or `rooms[3].zoneRef`.

| Method & path | Body → result | Refusals |
|---|---|---|
| `GET /api/v1/rooms/setup-status` | `{ empty, rooms, types: [{ id, code, name, activeRooms, plannedRooms }] }`; `empty` = no rooms and no room types yet (the web then offers the guided setup) | |
| `POST /api/v1/rooms/setup` + header `Idempotency-Key` (UUID) | `{ categories:[{ref,name}], types:[{ref,name,categoryRef,bedConfig,baseOccupancy,maxAdults,maxChildren,maxOccupancy,extraBedAllowed,plannedRooms}], zones:[{ref,name}], features:[{ref,name}], rooms:[{number,typeRef,zoneRef,floor,featureRefs}] }` → 201 `{ categories, types, zones, features, rooms }` (counts). One transaction: all or nothing | 400 `VALIDATION_FAILED` (no key, bad field, unknown ref); 409 `DUPLICATE_NUMBER` (`fields`: number → `DUPLICATE_IN_BATCH`); 409 `SETUP_DONE` once rooms or types exist; 422 `IDEMPOTENCY_MISMATCH` (same key, other body). Same key + same body → the first 201 again |
| `GET /api/v1/rooms` | `[{ id, number, roomTypeId, roomTypeCode, roomTypeName, zoneId, zoneName, floor, features:[{id,code,name}], accessible, notes, status, version }]`, by number, archived included | |
| `POST /api/v1/rooms/bulk?dryRun=true` | `{ roomTypeId, zoneId, floor, featureIds, numbers }` → 200 `{ ok, problems: [{ number, reason: INVALID \| DUPLICATE_IN_BATCH \| EXISTS }] }`, nothing saved | 400 `TOO_MANY_ROOMS` (> 200), `VALIDATION_FAILED` (unknown or archived type/zone/feature) |
| `POST /api/v1/rooms/bulk` + `Idempotency-Key` | same body → 201 `{ created }` | as above; 409 `DUPLICATE_NUMBER` (`fields`: number → reason) |
| `PUT /api/v1/rooms/{id}` | `{ number, roomTypeId, zoneId, floor, featureIds, accessible, notes, version }` → 200 room | 409 `STALE` (version), `DUPLICATE_NUMBER`, `ARCHIVED` |
| `POST /api/v1/rooms/{id}/archive` · `/restore` | `{ reason }` (required) → 200 room | 409 `IN_USE` (a `RoomUsageCheck` objects; message says why), `NOT_ACTIVE`, `NOT_ARCHIVED`, `PARENT_ARCHIVED` |
| `GET·POST /api/v1/room-categories`, `room-zones`, `room-features` | `{ name, code?, sort? }` → 201 `{ id, code, name, sort, status, version }`; code made from the name (`Pool side` → `POOL_SIDE`) and fixed after | 409 `DUPLICATE_NAME` |
| `PUT /api/v1/room-categories\|room-zones\|room-features/{id}` | `{ name, sort?, version }` → 200 | 409 `STALE` |
| `POST …/{id}/archive` · `/restore` | `{ reason }` → 200 | 409 `IN_USE` while active rooms (category: active room types) use it |
| `GET·POST /api/v1/room-types`, `PUT /api/v1/room-types/{id}` | `{ name, code?, categoryId, bedConfig, baseOccupancy, maxAdults, maxChildren, maxOccupancy, extraBedAllowed, plannedRooms, sort?, version }` → `{ …, categoryName, activeRooms, status, version }` | 400 `maxOccupancy`: `BELOW_BASE_OCCUPANCY` / `BELOW_MAX_ADULTS`; 409 `STALE`, `DUPLICATE_NAME` |
| `POST /api/v1/room-types/{id}/archive` · `/restore` | `{ reason }` → 200 | 409 `IN_USE` ("still has 2 rooms") |

**Room status (2.3-M3; D-467…D-471).** Each room in `GET /api/v1/rooms` also carries `occupancy`, `housekeeping`, `service`, `roomStatus` (READY, VC, VD, OC, OD, OOS, OOO), `statusVersion` and `allowedChanges: [{ to, reasonRequired }]` (only the changes the caller may make; empty for archived rooms).

| Method & path | Body → result | Refusals |
|---|---|---|
| `POST /api/v1/rooms/{id}/status` (any of `housekeeping.tasks_complete`, `housekeeping.inspect`, `rooms.status_update`, `rooms.status_override`) | `{ dimension: "HOUSEKEEPING", to, expectedVersion, reasonCode?, note? }` → 200 room | 400 `VALIDATION_FAILED` (`fields.dimension` NOT_HERE for OCCUPANCY/SERVICE, `fields.note` REQUIRED when the rule needs a reason); 409 `INVALID_TRANSITION` (`fields`: each allowed target → `ALLOWED`), `STALE` (names who changed it), `ARCHIVED` |
| `GET /api/v1/rooms/{id}/status-history?limit=50` (`rooms.read`) | `[{ id, dimension, from, to, derivedBefore, derivedAfter, source, override, reasonCode, note, actor, at }]`, newest first, at most 200 | 404 |
| `GET /api/v1/rooms/status-summary` (`rooms.read`) | `{ total, counts: { READY, VC, VD, OC, OD, OOS, OOO } }`, active rooms only | |

Occupancy changes only through `RoomsApi.checkIn/checkOut` inside pms-service (no REST): `NOT_READY`, `ROOM_OCCUPIED`, `STAY_MISMATCH`, `NOT_OCCUPIED`; idempotent by `stayRef`. Archiving an occupied room → 409 `IN_USE`.

**Room blocks (2.3-M4; D-472…D-476).** Read = `rooms.read`; change = `rooms.block` (ADMIN, MANAGER). Dates `YYYY-MM-DD`, resort dates, both included. The room list also carries `blockedUntil`.

| Method & path | Body → result | Refusals |
|---|---|---|
| `GET /api/v1/room-blocks?state=&roomId=&from=&to=` | `[{ id, roomId, number, roomTypeId, roomTypeName, kind, from, to, reasonCode, note, state, createdBy, createdAt, endedBy, endedAt, endReason, waitingForJob, version }]`; default SCHEDULED + ACTIVE, `state=ALL` for all | |
| `POST /api/v1/room-blocks` + `Idempotency-Key` | `{ roomId, kind: OOO\|OOS, from, to, reasonCode: MAINTENANCE\|DEEP_CLEAN\|RENOVATION\|OWNER_USE\|OTHER, note? }` → 201 block (ACTIVE when it starts today, else SCHEDULED) | 400 `VALIDATION_FAILED` (`from` PAST, `to` REQUIRED/BEFORE_FROM, `note` REQUIRED for OTHER); 404; 409 `BLOCK_OVERLAP` (`fields`: blockId, from, to), `ROOM_OCCUPIED` (from today), `ARCHIVED` |
| `POST /api/v1/room-blocks/{id}/extend` | `{ to, version }` → 200 | 400 `to` NOT_LATER; 409 `STALE`, `BLOCK_OVERLAP`, `NOT_OPEN` |
| `POST /api/v1/room-blocks/{id}/release` | `{ reason, version }` → 200 (room IN_SERVICE, housekeeping DIRTY) | 409 `STALE`, `NOT_ACTIVE` |
| `POST /api/v1/room-blocks/{id}/cancel` | `{ reason, version }` → 200 | 409 `STALE`, `ALREADY_STARTED` (release it instead), `NOT_OPEN` |
| `GET /api/v1/room-blocks/job` | `{ lastRunAt, activated, released, lastError }` (this instance's last run) | |

**Room board and housekeeping (2.3-M5; D-478…D-481).**

| Method & path | Result | Permission |
|---|---|---|
| `GET /api/v1/rooms/board?zoneId=&floor=&roomTypeId=&roomStatus=` | `{ total, counts: {READY, VC, VD, OC, OD, OOS, OOO}, rooms: [{ id, number, roomTypeId, roomTypeCode, roomTypeName, zoneId, zoneName, floor, roomStatus, occupancy, housekeeping, service, statusVersion, allowedChanges, blockedUntil, since, nextBlock: {kind, from, to} \| null }] }`. Active rooms; zone order, floor, number. `total`/`counts` after zone, floor, type filters, before `roomStatus`. 400 `roomStatus` INVALID | `rooms.read` |
| `GET /api/v1/rooms/{id}/blocks-summary` | `{ last30, last90, upcoming }` (blocks not cancelled touching the last 30/90 days; planned ones to come). 404 | `rooms.read` |
| `GET /api/v1/rooms/stream` (`text/event-stream`) | Messages: `ready` `{at, view: board\|phone}`; `room` (a board tile as above, with the subscriber's own `allowedChanges`; or for phone subscribers `{id, number, roomTypeName, zoneName, floor, housekeeping, occupied, statusVersion, listed}`); `removed` `{id}` (archived); `reload` `{}` (many rooms changed); `ping` `{}` every 25 s. Sent after commit only. Ends when the token expires (reconnect with a new token, then reload once). 5 streams per user, the oldest closes. Send the bearer token in the `Authorization` header (read with `fetch`, not `EventSource`) | `rooms.read` (board) or `housekeeping.tasks_read_own` (phone) |
| `GET /api/v1/housekeeping/inspection-queue` | `{ inspectionRequired, rooms: [{ id, number, roomTypeName, zoneName, floor, since, cleanedBy, statusVersion }] }`: vacant, in service, CLEAN, oldest first; empty when inspection is off | `housekeeping.inspect` |
| `GET /api/v1/housekeeping/rooms` | `[{ id, number, roomTypeName, zoneName, floor, housekeeping, occupied, statusVersion, listed: true }]`: in service, DIRTY or CLEANING, CLEANING first; no guest data. Every such room until 2.4 assigns tasks (D-480) | `housekeeping.tasks_read_own` or `housekeeping.tasks_complete` |

Start, Finish, Pass and Fail all use `POST /api/v1/rooms/{id}/status` (§4a, M3).

Room numbers: letters, digits and dashes, up to 10 (`101`, `C1`, `PV-2`); unique for ever ignoring case, archived rooms included. The web turns a range, a count or a list into explicit numbers; the server only checks them. Every change writes an audit row (`pms.audit_event`, before/after, reason).

## 5. Events (increment 2)

| Topic | Event | Producer | Payload (beyond the envelope) |
|---|---|---|---|
| `leads.v1` | `LeadCreated` v1 | lead-service | `leadId, publicReference, source, createdAt`. No guest contact data; consumers fetch it if they're allowed |
| `leads.v1` | `LeadClaimed` v1 | lead-service | `leadId, claimedBy (employee id), claimedAt` |
| `rooms.events` | `RoomTypeCapacityChanged` v1 | pms-service (2.3-M2, ADR-008) | `roomTypeId, roomTypeCode, activeRooms, effectiveFrom` (resort date). One per type per transaction, after setup, bulk add, archive, restore, a type change of a room, a new type. Schema: `pms-service/src/main/resources/events/rooms.events/RoomTypeCapacityChanged.v1.json`, checked by `EventSchemaTest` |
| `rooms.events` | `RoomStatusChanged` v1 | pms-service (2.3-M3) | `roomId, number, dimension, from, to, derived, source (USER, SYSTEM, FRONT_OFFICE), at`. Every status change; no guest data |
| `rooms.events` | `RoomReady` v1 | pms-service (2.3-M3) | `roomId, roomTypeId, at`. When the derived code becomes READY |
| `rooms.events` | `CleaningRequired` v1 | pms-service (2.3-M3) | `roomId, reason (CHECKOUT, FAILED_INSPECTION, MANUAL, AFTER_BLOCK since 2.3-M4; DAILY later), at`. When a room becomes DIRTY |
| `rooms.events` | `RoomBlocked` v1 | pms-service (2.3-M4) | `blockId, roomId, roomTypeId, kind (OOO, OOS), from, to, at`. On create (planned blocks too) and on extend; no free text |
| `rooms.events` | `RoomUnblocked` v1 | pms-service (2.3-M4) | `blockId, roomId, roomTypeId, kind, from, to, reason (RELEASED, CANCELLED), freedFrom, at` |

Envelope: `eventId, eventType, eventVersion, occurredAt, producer, correlationId, aggregateId` (Blueprint §5).
