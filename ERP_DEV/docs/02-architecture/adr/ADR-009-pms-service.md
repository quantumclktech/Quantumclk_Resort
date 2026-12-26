# ADR-009: pms-service: rooms, reservations, front office and housekeeping in one service

- Status: **Accepted** (2026-12-26, unit 2.3-M1 with 2.1-A1's service part; approved by Ashish with the [platform ADR pack plan](../../03-phases/phase-2/2.1-A1-platform-adr-pack-PLAN.md)).
- Builds on: D-232 (one pms-service, answers ADR-004 D-1), [ADR-004](ADR-004-data-and-platform.md) §B, [ADR-007](ADR-007-rbac-model.md) (permissions), [ADR-008](ADR-008-events-kafka-outbox.md) (events); plans [2.1](../../03-phases/phase-2/2.1-ota-PLAN.md) stage A, [2.3](../../03-phases/phase-2/2.3-room-status-PLAN.md) §13, [2.4](../../03-phases/phase-2/2.4-frontoffice-housekeeping-PLAN.md).
- Decisions recorded here: D-460.
- Audience: developers building Waves 2 and 3 (2.3-M2…M7, 2.1-A2…A5, 2.4).
- SOW: ERP-02 (reservations), ERP-03 (room status), ERP-04 (front office), ERP-05 (housekeeping).

## Context

Rooms, stock, bookings, stays and housekeeping change together: blocking a room lowers stock, check-in changes the stay, the room and the cleaning list at once. As separate services these needed sagas with PENDING and FAILED states (2.3 §5). D-232 merged them into one deployable with strict modules inside, following engineering rule #17 ("modular monolith first"). The sub-plans left the port, database, schemas and module rules to this ADR.

## Decision

### 1. Service
| Item | Value |
|---|---|
| Name | `pms-service` (Maven module `services/pms-service`) |
| Port | **8096** |
| Database / user | `pms_db` / `pms_svc` (least privilege, owns its schemas only) |
| Package root | `com.quantumclk.erp.pms` |
| Skeleton built in | **2.3-M2** (replaces the skeletons of 2.1-A2, 2.3-M2 and 2.4) |

### 2. Modules
| Module | Postgres schema | Java package | Owns | Built in |
|---|---|---|---|---|
| rooms | `rooms` | `…pms.rooms` | categories, room types, rooms, features, status engine, blocks, status history | 2.3-M2…M7 |
| reservations | `reservations` | `…pms.reservations` | rate plans, rates, restrictions, `inventory_day`, bookings | 2.1-A2…A5 |
| frontoffice | `frontoffice` | `…pms.frontoffice` | business date, arrivals, registration, assignment, stays, night audit | 2.4-F1…F8 |
| housekeeping | `housekeeping` | `…pms.housekeeping` | tasks, inspection, minibar, lost and found | 2.4-H1…H4 |
| shared | `pms` | `…pms.shared` | `outbox_event`, `processed_event` (ADR-008), `idempotency_key`, `audit_event` (append-only trigger), `job_run` | 2.3-M2 |

Flyway runs once per service with the schemas in its `schemas` list; each module's migrations live in `db/migration/<module>/`.

### 3. Module rules (enforced by ArchUnit, D-344)
1. A module calls another only through that module's public interface in its root package (`RoomsApi`, `InventoryApi`, `StaysApi`, `HousekeepingApi`). Entities, repositories and services stay package-private or in an `internal` sub-package.
2. No module reads or writes another module's tables, in JPA or in SQL.
3. A change across modules runs in **one transaction** started by the calling module (for example: OOO block = block row + `inventory_day.out_of_service` + room status + history + outbox event, all or nothing). No sagas, no PENDING/FAILED states inside pms-service.
4. Events **to other services** go through the outbox (ADR-008). Inside pms-service, modules call each other directly; no Kafka between modules.
5. The ArchUnit test fails the build on any breach; it is written in 2.3-M2 before the first module code.

If a module ever needs to become its own service, it is split along these lines: its interface becomes REST/events and its schema moves to a new database.

### 4. Security and routing
- `erp-security` (D-419) as in access-service; every endpoint has a permission rule (R8 checks). Permissions are added to the catalogue in the unit that enforces them (D-417 pattern).
- Gateway routes added with the first endpoint of each module: `/api/v1/rooms/**`, `/api/v1/reservations/**` (+ rate and inventory paths), `/api/v1/stays/**`, `/api/v1/housekeeping/**` → `:8096`.
- Internal APIs for other services (`/internal/v1/...`) use service tokens, as in 2.5 §6.

### 5. Events published (first set; schemas added by the producing unit)
`rooms.events`: RoomStatusChanged, RoomReady, RoomBlocked, RoomUnblocked, RoomTypeCapacityChanged, CleaningRequired · `inventory.events`: AvailabilityChanged · `rates.events`: RateChanged · `reservations.events`: ReservationCreated/Modified/Cancelled, NoShowMarked · `stays.events`: CheckedIn, CheckedOut, StayExtended.

## Consequences
- The OOO block and check-in/check-out become simple transactions; the 2.3 saga and its retry job are not built.
- One service to run instead of four on the PC and the server (saves about 1.5 GB RAM).
- The module rules depend on the ArchUnit test; without it the modules would leak into each other within weeks.
- pms-service is the largest service. Its CI job runs the module tests in parallel.

## Alternatives considered
- **Four services with sagas** (original 2.1/2.3/2.4 plans, D-150): rejected by D-232.
- **One ERP monolith including billing and channel:** billing has different security and audit needs and channel talks to outside systems; both stay separate (ADR-004 D-1 option c rejected).
