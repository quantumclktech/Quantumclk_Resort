# Module: Rooms (SOW ERP-01 Property Management: room master)

Status: **2.3-M2 slice 2, room master API built** (2026-12-26). Next: slice 3, the guided setup and the Rooms page in the web app. Plan: [2.3-M2](../03-phases/phase-2/2.3-M2-pms-skeleton-room-setup-PLAN.md). API: [api.md §4a](../02-architecture/api.md). Service: [pms-service](../../services/pms-service/README.md) (:8096, `pms_db`, schema `rooms`). Decisions: D-152 (the five room types), D-463 (guided setup), D-464 (zones list, archive guard, empty database), D-465 (permissions).

## What it holds

| Thing | Example | Why it exists |
|---|---|---|
| **Room category** | Premium, Cottage | Groups room types on the website and in reports |
| **Room type** | Premium Queen (2 guests, up to 3, 14 planned) | What a guest books and what is priced (rates come in 2.1-A2) |
| **Zone** | Main building, Cottage zone | Where a room is: groups the room board and housekeeping (D-464) |
| **Feature** | Garden view, Private pool | Shown on a room; helps pick one for a guest |
| **Room** | 101, C1 | One sellable key, of one type, in one zone |

Nothing is ever deleted. **Archive** hides an entry from new choices and keeps history; **restore** brings it back. Both need a reason, which the audit log keeps.

## How rooms get in (for admins)

1. On a new system there are no rooms (the database starts empty, D-464). Users with `rooms.configure` (ADMIN) see the **guided setup**: start from the Golden Hills template (the five types of D-152, editable) or from scratch; then types, zones and features, then rooms (a range like 101–114, a count like 12 rooms from C1, or a list), then review and save. *(Web screens: slice 3.)*
2. The save is all or nothing. If anything is wrong, nothing is saved and the screen points at the exact field.
3. After that, the **Rooms** page adds more rooms in batches (up to 200 at a time), edits and archives them.

## Rules the server keeps (and why)

- **Room numbers**: letters, digits and dashes, up to 10. Unique for ever, ignoring case: `c1` and `C1` are the same room, and an archived room keeps its number so old stays and bills never point at two rooms.
- **Guests per type**: maximum ≥ base and ≥ maximum adults; base 1–20, maximum 1–40.
- **Codes** (`PREMIUM_QUEEN`) are made from the name once and never change, because events and reports carry them. Renaming changes only the name.
- **Archive is refused while in use**: a type or zone with active rooms, a category with active types, a room that any `RoomUsageCheck` objects to (future stays, OTA mapping and website pages register checks when they are built; D-464).
- **Two people editing**: every edit carries the version it started from; a stale one gets 409 `STALE` and the screen asks to reload.
- **Double clicks**: setup and bulk add need an `Idempotency-Key`; the same key returns the first result instead of saving twice.

## For developers

- Code: `com.quantumclk.erp.pms.rooms` (root: `RoomsApi`, `RoomUsageCheck`, the only things other modules may use) and `rooms.internal` (controllers, `RoomService`, `RoomListService`, `CapacityEvents`, `Checks`). Plain `JdbcTemplate`, no JPA.
- Tables (`V2__rooms_master.sql`): `rooms.room_category`, `room_type`, `room_zone`, `room_feature`, `room` (unique index on `lower(number)`), `room_feature_link`.
- Shared helpers in `pms.shared`: `Idempotency` (table `pms.idempotency_key`), `AuditLog` (`pms.audit_event`, append-only), `ApiException`, `Actor`.
- Room-number writes take one advisory lock, so the duplicate check before a save is final; the unique index is the backstop.
- **Event**: `RoomTypeCapacityChanged` v1 on `rooms.events` through the outbox (ADR-008): `{ roomTypeId, roomTypeCode, activeRooms, effectiveFrom }`, one per type per transaction. Its JSON Schema lives in `src/main/resources/events/rooms.events/`; `EventSchemaTest` checks every event the service writes against it (Q-220, D-466). Consumer: inventory (2.1-A4).
- To block archiving a room from another module: add a bean implementing `RoomUsageCheck` that returns a reason in plain words.
- Tests: `RoomSetupTest` (API contract, 15), `EventSchemaTest`, `PermissionRulesTest` (generated allow/deny per endpoint), `ModuleRulesTest`.
