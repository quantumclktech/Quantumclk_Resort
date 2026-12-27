# Module: Housekeeping (SOW §19 Housekeeping & Room Readiness)

Housekeeping lives in pms-service next to rooms ([ADR-009](../02-architecture/adr/ADR-009-pms-service.md)). Room status
itself (dirty, cleaning, clean, inspected) is the rooms module's status engine ([rooms.md](rooms.md)); this module gives
housekeeping staff their own screens and roles. Built in 2.3-M5 ([plan](../03-phases/phase-2/2.3-M5-room-board-PLAN.md),
D-478…D-482). Task assignment, the housekeeping dashboard, minibar and lost & found come with 2.4.

## Who does what

| Role | Can | Can't | Sign-in |
|---|---|---|---|
| **Housekeeping Supervisor** (`HOUSEKEEPING_SUPERVISOR`) | See rooms and the room board, start and finish cleaning, **pass or fail** a clean room (inspection queue) | Block rooms, set up rooms, override a status, anything outside housekeeping | Password + OTP, device remembered 7 days |
| **Housekeeper** (`HOUSEKEEPER`) | See the rooms to clean on the phone view and **Start / Finish** them | Inspect, block, set up rooms, see the full room list or any guest details | Password + OTP, device remembered 7 days |

- Only an **Administrator** with "Give roles" (`roles.assign`) can make someone a Housekeeper or Housekeeping Supervisor, or change between the two. Their main department is **Housekeeping**. A Sales Admin can't (D-481).
- Neither role holds a sensitive permission, so no second Administrator's approval is needed (D-440).
- The client still has to confirm the role list (Q-050) and who inspects (Q-059). Who holds what lives only in `infra/auth0/tenant/tenant.yaml` and `role-bundles.json`, so a different answer means changing those two files, not the code.

## The screens (web: M5 slices 3–4)

- **Inspection queue**: vacant rooms marked clean, oldest first, with who cleaned them; **Pass**, or **Fail** with a reason. Empty with a note when inspection is switched off.
- **My rooms** (phone): rooms that need cleaning, the ones being cleaned first, big Start / Finish buttons, live updates. Until 2.4 assigns tasks it shows **every** room that needs cleaning, not only one's own (D-480).

## For developers

- API: [api.md §4a](../02-architecture/api.md) "Room board and housekeeping" (`/api/v1/housekeeping/inspection-queue`, `/api/v1/housekeeping/rooms`, the stream). Start/Finish/Pass/Fail use `POST /api/v1/rooms/{id}/status`.
- Code: `pms-service` `rooms.internal.BoardService`, `BoardController`, `BoardStream`. Tests: `BoardApiTest`, `BoardStreamTest`.
- Roles: access-service `JobRole`, Flyway `V13__job_role_housekeeping.sql` (job role, role rules, role requests), `AssignmentService` (main department Housekeeping), `InviteMailer` (role name in the invite); Auth0 `tenant.yaml` roles + login Action `STAFF_ROLES` / `MFA_RULES`. Tests: `HousekeepingRolesTest`, `V13MigrationTest`, `roles.test.mjs`, `staff-login.test.mjs`, `RoleBundlesTest`, web `roles.test.ts`.
