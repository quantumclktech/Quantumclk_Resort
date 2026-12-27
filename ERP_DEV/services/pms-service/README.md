# pms-service

Rooms, reservations, front office and housekeeping as **modules of one service** ([ADR-009](../../docs/02-architecture/adr/ADR-009-pms-service.md), D-232). SOW ERP-02, ERP-03, §19. Port **8096**, database `pms_db` (login `pms_svc`).

## Modules
| Package | Schema | Holds | Built from |
|---|---|---|---|
| `rooms` | `rooms` | categories, types, zones, features, rooms; room status, history, check-in/out for front office (2.3-M3); out-of-order / out-of-service blocks and their job (2.3-M4); room board, live stream, inspection queue and housekeeper phone list (2.3-M5); API in [api.md §4a](../../docs/02-architecture/api.md), guide [rooms.md](../../docs/04-modules/rooms.md) | 2.3-M2 |
| `reservations` | `reservations` | rate plans, rates, inventory, bookings | 2.1-A2 |
| `frontoffice` | `frontoffice` | business date, stays, night audit | 2.4-F1 |
| `housekeeping` | `housekeeping` | tasks, inspection, minibar, lost and found | 2.4-H1 |
| `shared` | `pms` | security, errors, correlation id; tables `outbox_event`, `processed_event`, `audit_event` (append-only), `idempotency_key` | 2.3-M2 |

**Module rule (ADR-009 §3, `ModuleRulesTest`):** another module may use only a module's root package (its `*Api` interfaces and value types). Everything else, and every entity and repository, goes in `<module>.internal`. The build fails otherwise.

## Run
1. `ERP_DEV/.env` needs `PMS_DB_PASSWORD` (see `.env.example`), and Postgres needs `pms_db` (a fresh volume creates it; an older volume once by hand, DAY-ONE).
2. `ERP_DEV/run-pms-service.sh` (Linux/macOS) or `run-pms-service.ps1` (Windows): installs erp-security, erp-security-test and erp-events, then `spring-boot:run` on :8096.
3. Through the gateway: `/api/v1/rooms/**` (including the live stream `/api/v1/rooms/stream`), `/api/v1/housekeeping/**`, `/api/v1/room-blocks/**`, `/api/v1/room-types|room-categories|room-zones|room-features/**`.

`PMS_DEV_SEED=true` (dev only) loads 36 sample rooms with made-up numbers into an empty `pms_db` at start-up; see [rooms.md](../../docs/04-modules/rooms.md).

Events go out through the outbox (`erp.events.schema=pms`) to Kafka at `KAFKA_BOOTSTRAP_SERVERS` (default `localhost:9092`).

## Test
From `ERP_DEV/services`: `./mvnw -pl pms-service -am verify` (CI job `service (pms-service)`; Testcontainers Postgres, Docker needed).
