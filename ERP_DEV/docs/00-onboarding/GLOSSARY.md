# Glossary

| Term | Meaning here |
|---|---|
| **Access token** | Short-lived signed JWT that Auth0 issues; sent as `Authorization: Bearer …` on API calls |
| **Admin / ADMIN** | Staff role that manages employee accounts (SOW/SRS "Super Admin", Owner/MD) |
| **ADR** | Architecture Decision Record (`docs/02-architecture/adr/`) |
| **Audience (`aud`)** | Token claim naming who the token is for; our APIs accept only `erp-api` |
| **Claim (a lead)** | A Sales Executive takes ownership of an unclaimed lead; atomic, so only one can win |
| **Composite role** | (Keycloak era) a role containing other roles. On Auth0 a job role is an RBAC role that holds API permissions |
| **Conversion** | Turning a lead into a reservation. Phase 1 only *requests* it; a reservation is confirmed by the Reservation module later |
| **Correlation ID** | ID that follows one request across services and logs (`X-Correlation-Id`) |
| **Membership (role) / MEMBERSHIP** | Staff role that keeps membership records and verifies membership payments (2.2-R5, D-432); renewals and RFID cards come with 2.7. Not to be confused with a resort member (guest) |
| **Permission-change marker** | Redis key `erp:permchanged:<user>` with the time of a role, department or OTP change; the gateway refuses that person's older tokens (401 `PERMISSIONS_CHANGED`) so the change applies at their next click (2.2-R5, D-434) |
| **Set-password link (ticket)** | One-time Auth0 link (72 h) in the staff invite email; using it sets the password and marks the email verified. (Keycloak era: "execute-actions email") |
| **Gateway** | `api-gateway`, the single entry for API calls (Spring Cloud Gateway) |
| **Idempotency key** | Client-chosen ID that makes a retried request safe (no duplicates) |
| **Inquiry / enquiry** | A guest's request for information sent from the website; stored as a lead |
| **JWKS** | The identity provider's (Auth0's) published public keys; services use them to check token signatures |
| **Lead** | A sales opportunity created from an inquiry; it is not a booking |
| **Outbox** | Table where an event is saved in the same DB transaction as the business change, then published to Kafka |
| **Permission catalogue** | The one list of staff permissions (`erp-security` `erp/permission-catalog.json`, 2.2-R4). Each permission has its module, SOW §22 control and a status: ENFORCED (an endpoint checks it), MENU (only opens a menu entry), RESERVED (granted, feature not built yet). The same file holds the menu rules behind `/me` `modules`. The build checks it against the code and `tenant.yaml` |
| **Assignable-roles table** | access_db `role_assignment_rule` (2.2-R6a, D-222, D-447): for each permission, which roles its holder may GIVE directly or only REQUEST. Create employee, Change role and department moves all read it; `GET /api/v1/admin/role-rules` shows it |
| **Four-eyes approval** | A sensitive role (today ADMIN) is given only when a second Administrator approves the first one's request, both with a fresh OTP; refused while only one usable Administrator exists (2.2-R6a, D-224, D-443) |
| **Room type** | What a guest books and what is priced, e.g. Premium Queen: base and maximum guests, beds, planned number of rooms (pms `rooms.room_type`, D-152, 2.3-M2) |
| **Room category** | A group of room types for the website and reports, e.g. Premium, Cottage (pms `rooms.room_category`) |
| **Zone** | Where a room is (a building or area), an admin-managed list; groups the room board and housekeeping (pms `rooms.room_zone`, D-464) |
| **Room status** | The code shown for a room, made from occupancy, housekeeping and service (2.3-M3): **READY** (vacant, inspected, or clean when inspection is off), **VC** vacant clean (waiting for inspection), **VD** vacant dirty, **OC/OD** occupied clean/dirty, **OOS** out of service (not sold, can still be shown), **OOO** out of order (broken, not sold) |
| **Inspection** | A supervisor's check of a cleaned room before it is sold (CLEAN → INSPECTED, or back to DIRTY with a reason); a setting, on by default (D-470, Q-059) |
| **Status override** | A change outside the usual order (`rooms.status_override`): needs a reason, audited, marked in the room's history (D-469, D-471) |
| **Room block** | A room taken out of use for set dates with a reason (2.3-M4): **out of order** (OOO, broken: not sold) or **out of service** (OOS, short problem: sold but no check-in). Planned → running → released, or cancelled before it starts; the room comes back dirty |
| **Room board** | One screen with every room as a coloured tile (with its status in words) and a count per status; updates live (2.3-M5) |
| **Inspection queue** | Vacant rooms marked clean and waiting for a supervisor to pass or fail them, oldest first (2.3-M5) |
| **Phone view / My rooms** | The housekeeper's screen: rooms that need cleaning, with Start and Finish (2.3-M5) |
| **Server-sent events (SSE)** | A web connection the server keeps open to push small messages (here: room changes) to the browser as they happen |
| **Room feature** | Something a room has, e.g. Garden view, Private pool (pms `rooms.room_feature`) |
| **Guided room setup** | The 4-step wizard an admin uses when no rooms exist: types, zones and features, rooms (range, count or list), review; saved all at once (D-463) |
| **Role bundles** | `erp-security` `erp/role-bundles.json`: which permissions each Auth0 role holds, generated from and checked against `tenant.yaml` (2.2-R6a, D-446) |
| **Role request** | A request to change an employee's role (access_db `role_request`): kind REQUEST (a Manager asks, an Administrator decides) or FOUR_EYES; the requester never decides it; expires after 7 days (2.2-R6a, D-444) |
| **Sensitive permission** | A permission marked `"sensitive": true` in the permission catalogue (`roles.assign`, `employees.manage`, D-440; `grants.manage`, D-453); a role holding one is a sensitive role and needs four-eyes to be given |
| **Temporary grant** | One extra permission for one employee for 1 hour to 7 days, with a reason (D-148, 2.2-R6b): given by an Administrator (`grants.manage`), a sensitive one only with a second Administrator; stored in access_db `temporary_grant` and copied to Auth0 as a user-level permission, so it appears in the token like a role permission; removed by revoke or at expiry. |
| **PKCE** | Proof Key for Code Exchange; protects the browser login code flow |
| **Realm** | (Keycloak era, removed in 2.0-I8a) an isolated user space. On Auth0: separate connections and APIs for staff and guests |
| **Refresh token** | Longer-lived token used to get new access tokens; rotated on every use |
| **Required action** | (Keycloak era) a step forced before login. On Auth0: MFA enrolment at the first sign-in |
| **Sales Admin / SALES_ADMIN** | Staff role for the sales team lead (2.2-R5, D-431): Sales Performance, lead oversight, membership verification as fallback, and managing **Sales Executives only** (`employees.manage_sales`). Not the Administrator (ADMIN), who keeps the audit log, roles and every employee. Before R5 the ADMIN role was shown as "Sales Admin" |
| **Sales Executive / SALES_EXECUTIVE** | Staff role that works leads (CR-001) |
| **Scope (record scope)** | Which records a user may see even when they hold a permission (e.g. own leads only). For staff it comes from the token: `https://goldenhills/property_id` and `https://goldenhills/departments`, read by `Scope` in erp-security; a record outside it answers 404 (2.2-R3, D-422) |
| **Property** | One resort in access_db (`property`); today only `GHR`, Golden Hills Resort (D-149) |
| **Department** | A unit of a property (FRONT_OFFICE, HOUSEKEEPING, SALES …); codes travel in the staff token; placeholders until Q-053 (D-423) |
| **Employee assignment** | A department an employee works in; one primary, optional extras (access_db `employee_assignment`, 2.2-R3) |
| **SLA (claim SLA)** | Deadline for claiming a new lead (proposed 5 min, later increment) |
| **SSO session** | The Auth0 login session behind the tokens; ends on logout, idle timeout or max lifespan |
