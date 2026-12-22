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
