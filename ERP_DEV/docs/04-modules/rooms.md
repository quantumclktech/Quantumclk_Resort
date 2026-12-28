# Module: Rooms (SOW ERP-02 "Multiple room categories", ERP-03 Front Office: the room master)

Status: **2.3-M2 merged** (PR #38); **2.3-M3 room status engine** merged (PR #39); **2.3-M4 room blocks** slices 1 (API) and 2 (web) built 2026-12-26 ([plan](../03-phases/phase-2/2.3-M3-room-status-engine-PLAN.md)). Plan: [2.3-M2](../03-phases/phase-2/2.3-M2-pms-skeleton-room-setup-PLAN.md). API: [api.md §4a](../02-architecture/api.md). Service: [pms-service](../../services/pms-service/README.md) (:8096, `pms_db`, schema `rooms`). Decisions: D-152 (the five room types), D-463 (guided setup), D-464 (zones list, archive guard, empty database), D-465 (permissions).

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

Open **Rooms** in the menu (you need `rooms.read` to see it, `rooms.configure` to change anything).

**The first time (no rooms yet): the guided setup.**
1. **Start.** Choose **Start from the Golden Hills room mix** (Premium Queen, Premium Twin, Suite, Wooden Cottage, Private Pool Cottage, filled in from D-152 and marked "to be confirmed": check each row) or **Start from scratch**.
2. **Room types.** One box per type: name, category (type a new one or pick one you used), beds, guests included, max adults, max children, max guests, extra bed, rooms planned. A problem shows under its field, and **Next** waits until all are fixed.
3. **Zones and features.** Add at least one zone (a building or area, e.g. "Cottage zone"). Features are optional ("Garden view"). Click an idea to add it, or type your own.
4. **Rooms.** For each room type, give the numbers one of three ways: **a range** (From 101 To 114; letters go in Prefix, so Prefix C, From 1 To 12 gives C1…C12), **a count** (first number C1, how many 12) or **a list** (type or paste 101, 102, 205). Pick the zone, floor and features for that batch. The tiles show the numbers; a red tile has a problem (hover for why: twice, already used by another type, wrong characters). Click **Add these rooms**. The badge counts against the plan ("12 of 12 rooms").
5. **Review.** Totals per type and zone. **Save rooms** saves everything at once. If the server refuses, nothing is saved and you are taken to the step with the problem.

You can stop at any time: the draft stays in this browser, and **Resume setup** brings it back. It is never sent anywhere before Save.

**Afterwards: the Rooms page.** Tabs **Rooms** (find, filter by type, show archived; **Add rooms** with the same three ways; edit a room; archive or restore with a reason), **Room types** ("2 of 12" rooms against the plan; add, edit, archive), **Zones & features** and **Categories** (add, rename, archive). An archive that would break something is refused with the reason (for example "This room type still has 2 rooms").

## Rules the server keeps (and why)

- **Room numbers**: letters, digits and dashes, up to 10. Unique for ever, ignoring case: `c1` and `C1` are the same room, and an archived room keeps its number so old stays and bills never point at two rooms.
- **Guests per type**: maximum ≥ base and ≥ maximum adults; base 1–20, maximum 1–40.
- **Codes** (`PREMIUM_QUEEN`) are made from the name once and never change, because events and reports carry them. Renaming changes only the name.
- **Archive is refused while in use**: a type or zone with active rooms, a category with active types, a room that any `RoomUsageCheck` objects to (future stays, OTA mapping and website pages register checks when they are built; D-464).
- **Two people editing**: every edit carries the version it started from; a stale one gets 409 `STALE` and the screen asks to reload.
- **Double clicks**: setup and bulk add need an `Idempotency-Key`; the same key returns the first result instead of saving twice.

## Room status (2.3-M3, D-467…D-471)

Each room has three parts, and the screen shows one code made from them:

| Part | Values | Who changes it |
|---|---|---|
| Occupancy | VACANT, OCCUPIED | Front office only, at check-in and check-out (`RoomsApi`; the stays unit) |
| Housekeeping | DIRTY, CLEANING, CLEAN, INSPECTED | Housekeeping, the supervisor, reception, the GM (rule table below) |
| Service | IN_SERVICE, OUT_OF_SERVICE, OUT_OF_ORDER | Blocks (2.3-M4); fixed at IN_SERVICE until then |

Code: **OOO** out of order, **OOS** out of service, **OC/OD** occupied clean/dirty, **READY** vacant and inspected (or clean when inspection is off), **VC** vacant clean waiting for inspection, **VD** vacant dirty. New rooms start VACANT·DIRTY (D-468), so they are cleaned before the first guest.

| Change | Permission | Reason |
|---|---|---|
| DIRTY → CLEANING → CLEAN | `housekeeping.tasks_complete` | |
| CLEAN → INSPECTED (pass), CLEAN → DIRTY (fail) | `housekeeping.inspect`, only when inspection is on | fail: required |
| CLEAN or INSPECTED → DIRTY | `rooms.status_update` | required |
| any other change | `rooms.status_override` (audited, marked in history) | required |

**On the Rooms page:** the **Status** column shows each room's code in words with a colour (Ready, Vacant dirty, …), and the **Status** filter narrows the list. If you may change a room, a small arrow next to its status opens a menu with only the changes you are allowed now (Start cleaning, Mark clean, Pass inspection, Mark dirty); a change that needs a reason asks for one. If someone changed the room a moment before you, you see "Room 101 was changed by … Check again." and the list reloads. **Edit** shows the room's last 20 status changes (who, when, why).

Inspection is on by default (`rooms.room_setting.inspection_required`, D-470; the client confirms under Q-059). Every change writes one history row (append-only, the database refuses edits) and a `RoomStatusChanged` event; reaching READY adds `RoomReady`, becoming DIRTY adds `CleaningRequired`. A stale tap gets 409 `STALE` ("changed by {name}, check again"). Check-in needs READY unless a GM override reason is given (audited `ROOM_CHECKIN_OVERRIDE`); check-out makes the room DIRTY. Both are idempotent by stay reference. A room with a guest can't be archived.

## Room blocks (2.3-M4, D-472…D-476)

A block takes a room out of use for set dates, with a reason. Both dates are included; dates are resort dates (India).

| Kind | Means | Effect |
|---|---|---|
| **Out of order (OOO)** | Broken, under repair or renovation | Not sold for those dates (room stock, once it exists in 2.1-A4); no check-in |
| **Out of service (OOS)** | A short problem, e.g. the AC is being checked today | Still sold; no check-in until it ends |

- **Make one** (`rooms.block`: ADMIN, MANAGER until the client answers Q-061): room, kind, from, to (always required), a reason (Maintenance, Deep clean, Renovation, Owner use, Other — Other needs a note). It can start today, but not in the past. A room with a guest in it today can only be blocked from a later date.
- **What happens:** on the first day the room shows OOO or OOS. After the last day it comes back by itself, **dirty**, and housekeeping is asked to clean it (both kinds, D-476). The block job checks every 5 minutes and catches up if the service was down.
- **Change it:** **Extend** moves the last day later. **Release** ends a running block early (with a reason), and the room comes back dirty. **Cancel** drops a block that hasn't started (with a reason). To change a planned block's dates, cancel it and make a new one. To shorten a running one, release it.
- **On the Rooms page:** a **Block** button per room opens a short form (kind, from, to, reason, note); the status column then says, for example, "Out of order until 29 Dec". The **Blocks** tab lists planned and running blocks (**Show ended** for the rest) with **Extend** (pick a later last day), **Release** (running) and **Cancel** (planned), each asking for a reason, and says when the block job last ran. **Edit** on a room lists its blocks.
- **Refused:** a block that overlaps another on the same room (touching dates overlap, because both ends count); a check-in to a blocked room; archiving a room with a planned or running block.

## Room board and live updates (2.3-M5, D-478…D-482)

- **What it is:** one screen with every room as a tile, grouped by zone (in the order set up in Room setup), then floor and number, with a count strip (Ready, VC, VD, OC, OD, OOO, OOS). Filters: zone, floor, type, status. Each tile shows its status in words, how long it has been in that status, "blocked until" or the next planned block.
- **Live:** a change anywhere (a housekeeper taps Finish, a block starts, a room is edited or archived) shows on every open board within about a second. The board says **Live**, or **Updating every 15 s** when the live connection is down (then it asks the server every 15 seconds).
- **Counts** above the board filter it when clicked. Room type, zone and floor narrow the board and the counts.
- **A tile** says its status in words with an icon and a colour, how long a clean or dirty room has waited, "Being cleaned", "Until 29 Dec" for a running block and "Block from 5 Jan" for the next one.
- **Click a tile** for the room drawer: its state, the status changes you may make, **Block room** (with `rooms.block`), the last 20 status changes, its blocks and how many it had in the last 30 and 90 days.
- **No connection:** the board keeps the last known rooms, says so, and tries again every 15 seconds.
- **Blocks → Calendar** shows 14 days, a row per room with a block and a bar per block; click a bar to extend, release or cancel it. A block released early ends on the day it was released.
- **A Manager** lands on the board after sign-in; the dashboard stays in the menu (D-482).
- **Why it can be trusted:** a change reaches the board only after it is saved (a refused or undone change never shows), and each person's tile carries only the actions their own permissions allow.
- **Housekeeping:** the **inspection queue** lists vacant, clean rooms waiting for inspection, oldest first, with who cleaned them (`housekeeping.inspect`). The **phone list** lists rooms that need cleaning, the ones being cleaned first, with no guest details; until front-office task assignment arrives (2.4) it is every room that needs cleaning, not only one's own (D-480).

## For developers

- **Sample rooms for local work:** set `PMS_DEV_SEED=true` in `ERP_DEV/.env` before pms-service starts on an **empty** `pms_db`: it loads the D-152 mix (Premium Queen 101–114, Premium Twin 201–205, Suite 301, Wooden Cottage C1–C12, Private Pool Cottage PV1–PV4; zones Main building and Cottage zone). **The numbers are made up.** It goes through the same setup save (audit actor `system:dev-seed`, five events) and never touches a database that already has rooms or types. Leave it empty to see the guided setup.

- Code: `com.quantumclk.erp.pms.rooms` (root: `RoomsApi`, `RoomUsageCheck`, the only things other modules may use) and `rooms.internal` (controllers, `RoomService`, `RoomListService`, `CapacityEvents`, `Checks`). Plain `JdbcTemplate`, no JPA.
- Tables (`V2__rooms_master.sql`): `rooms.room_category`, `room_type`, `room_zone`, `room_feature`, `room` (unique index on `lower(number)`), `room_feature_link`.
- Shared helpers in `pms.shared`: `Idempotency` (table `pms.idempotency_key`), `AuditLog` (`pms.audit_event`, append-only), `ApiException`, `Actor`.
- Room-number writes take one advisory lock, so the duplicate check before a save is final; the unique index is the backstop.
- **Event**: `RoomTypeCapacityChanged` v1 on `rooms.events` through the outbox (ADR-008): `{ roomTypeId, roomTypeCode, activeRooms, effectiveFrom }`, one per type per transaction. Its JSON Schema lives in `src/main/resources/events/rooms.events/`; `EventSchemaTest` checks every event the service writes against it (Q-220, D-466). Consumer: inventory (2.1-A4).
- **Status engine** (2.3-M3): `rooms.RoomStatus` (the code and `derive()`), `RoomState`, `RoomsApi.checkIn/checkOut`; `rooms.internal.StatusRules` (the rule table, data), `StatusService` (the one place a status changes: row lock, `status_version`, history row, events, audit), `OccupiedRoomCheck`, `Held` (the caller's permissions for `allowedChanges`). Tables in `V3__room_status.sql`: room columns `occupancy, housekeeping, service, stay_ref, status_version, status_changed_at`; `rooms.room_status_history` (append-only trigger); `rooms.room_setting`. Tests: `RoomStatusTest`, `StatusRulesTest`, `RoomStatusApiTest`, `RoomsApiTest`, `EventSchemaTest`.
- **Blocks** (2.3-M4): `rooms.RoomBlock`, `RoomBlockListener` (stock hook, called inside the block's transaction; may refuse; none registered until 2.1-A4), `RoomsApi.openOutOfOrderBlocks`; `rooms.internal.BlockRules` (pure rules), `BlockService` (one transaction per action, lock order block → room), `BlockJob` (every 5 min, session advisory lock, one transaction per block; `erp.pms.block-job.enabled`), `RoomBlocksController`, `OpenBlockCheck`. Table `rooms.room_block` (`V4__room_blocks.sql`). Tests: `BlockRulesTest`, `RoomBlocksApiTest`, `BlockJobTest` (calls `job.run(date)`), `BlockListenerTest`, `EventSchemaTest`.
- **Board and stream** (2.3-M5): `rooms.internal.BoardService` (reads: board, block counts, inspection queue, phone list), `BoardStream` (server-sent events: sent after commit through `RoomChanged`, each subscriber's own permissions, ends with the token, 5 per user, ping `erp.pms.stream.ping`), `BoardController`. Every write that changes a tile publishes `RoomChanged` (status changes in `StatusService.apply`, block events, room edit/archive/restore; setup, bulk add and type or zone renames publish a reload). **One instance only:** a second pms-service instance would have to feed its streams from `rooms.events` (Kafka). Stopping the gateway or pms-service normally can take up to 30 s while boards are open: the graceful shutdown waits for their streams. Tests: `BoardApiTest`, `BoardStreamTest` (real HTTP).
- To block archiving a room from another module: add a bean implementing `RoomUsageCheck` that returns a reason in plain words.
- Tests: `RoomSetupTest` (API contract, 15), `DevSeedTest` (3), E2E `e2e/tests/rooms.spec.ts`, `EventSchemaTest`, `PermissionRulesTest` (generated allow/deny per endpoint), `ModuleRulesTest`; web `src/rooms/numbers.test.ts` (7) and `Rooms.test.tsx` (22; status column, filter, menu, reason, stale tap, history: 2.3-M3; Block form, Blocks tab, until, drawer list: 2.3-M4). Blocks UI in `web/src/rooms/Blocks.tsx`.
- Web: `web/src/rooms/` (`RoomSetup.tsx` the wizard, `Rooms.tsx` the page, `shared.tsx` the batch input and type fields, `numbers.ts`). The menu entry comes from the catalogue module `rooms` (any of `rooms.read`).
