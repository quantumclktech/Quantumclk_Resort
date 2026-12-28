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

## The screens (menu Housekeeping)

The menu item shows for anyone who may see their rooms to clean, clean, or inspect. A Housekeeper has only this item and starts on **My rooms**; a Supervisor also has Rooms, and starts on the room board.

- **Inspection queue**: vacant rooms marked clean, oldest first, with who cleaned them; **Pass**, or **Fail** with a reason. Failing sends the room back to cleaning. Empty with a note when inspection is switched off.
- **My rooms** (phone): rooms that need cleaning, the ones being cleaned first, big Start / Finish buttons, live updates. Until 2.4 assigns tasks it shows **every** room that needs cleaning, not only one's own (D-480).
- **Both** are live, like the board ("Live", or "Updating every 15 s"). If someone changed the room first, the screen says who and shows the new state. Without a connection a tap says "No connection, try again."; the offline version comes with 2.3-M5b.
- After a tap the buttons rest for a moment, so a double tap can't finish a room that was just started or pass the next one.

For staff: [User Guide](../06-user-guides/user-guide.md) (draft).

## For developers

- API: [api.md §4a](../02-architecture/api.md) "Room board and housekeeping" (`/api/v1/housekeeping/inspection-queue`, `/api/v1/housekeeping/rooms`, the stream). Start/Finish/Pass/Fail use `POST /api/v1/rooms/{id}/status`.
- Code: `pms-service` `rooms.internal.BoardService`, `BoardController`, `BoardStream`. Tests: `BoardApiTest`, `BoardStreamTest`.
- Web: `web/src/housekeeping/Housekeeping.tsx` (both screens), `rooms/live.ts` `useLiveData`, `rooms/status.tsx` `useStatusTap`; menu entry: module `housekeeping` in `permission-catalog.json`; text in `web/src/i18n/en.json` (`hk.*`, `inspect.*`). Tests: `Housekeeping.test.tsx`, E2E `housekeeping.spec.ts` (skipped while Q-217 lasts), `App.test.tsx`, `MeModulesTest`, `PermissionCatalogTest`.
- Roles: access-service `JobRole`, Flyway `V13__job_role_housekeeping.sql` (job role, role rules, role requests), `AssignmentService` (main department Housekeeping), `InviteMailer` (role name in the invite); Auth0 `tenant.yaml` roles + login Action `STAFF_ROLES` / `MFA_RULES`. Tests: `HousekeepingRolesTest`, `V13MigrationTest`, `roles.test.mjs`, `staff-login.test.mjs`, `RoleBundlesTest`, web `roles.test.ts`.
