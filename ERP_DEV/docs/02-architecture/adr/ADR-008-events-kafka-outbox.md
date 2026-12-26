# ADR-008: Events between services: Kafka, transactional outbox, idempotent consumers

- Status: **Accepted** (2026-12-26, unit 2.1-A1; design approved by Ashish with the [platform ADR pack plan](../../03-phases/phase-2/2.1-A1-platform-adr-pack-PLAN.md)).
- Builds on: [ADR-004](ADR-004-data-and-platform.md) §A (the outbox row is the truth), §B.3 (no shared databases), §B.5 (idempotency), §B.6 (no personal data in events); D-212 (Kafka from the start); [ADR-005](ADR-005-hosting-backup-monitoring-cicd.md) §1.1 (memory budget), §3 (Kafka is not backed up, D-302).
- Decisions recorded here: D-459, D-462 (`docs/logs/DECISIONS.md`).
- Audience: every developer whose service sends or receives an event.
- Scope: the transport, the outbox, the relay, consumers, the event format and the topics. The code lives in the shared module `services/erp-events` (built in this unit).

## Context

From Wave 2 on, services must tell each other what happened: pms-service tells channel-service that stock changed, billing-service tells pms-service that a folio is settled, every service feeds reporting. D-212 chose Kafka from the start (Claude had recommended outbox polling first; ADR-004 D-2). The 2.1, 2.3 and 2.5 plans describe the pattern but leave the details "to the A1 ADR". No service has outbox code yet, so the pattern can be set once before the first producer is written.

The guarantee we need: **a committed change always produces its event, exactly once in effect, and a failed transaction produces none**, even while Kafka is down.

## Decision

### 1. Transport
- One **Kafka 4.x node in KRaft mode** (no ZooKeeper), official image `apache/kafka`, version pinned in `infra/docker-compose.yml` from the release notes on the day it is added.
- Heap 512 MB, container limit 1 GB (ADR-005 §1.1). Dev: bound to `127.0.0.1:9092`. Servers: internal Docker network only, SASL added in 2.10.
- **Kafka is not the system of record** and is not backed up (D-302). Starting it empty is safe: the outboxes re-send.

### 2. Transactional outbox (producers)
- Business code writes one `outbox_event` row **in the same database transaction** as the change. Business code never calls Kafka.
- `outbox_event`: `id` (UUID = the event id), `topic`, `aggregate_type`, `aggregate_id`, `type`, `version`, `payload` (JSONB), `correlation_id`, `occurred_at`, `sent_at` (null until sent), `attempts`, `last_error`.
- Each service has its own table in its own database (ADR-004 §B.3). The SQL is copied from `erp-events` into the service's Flyway migrations.

### 3. Relay
- A scheduled job in each service: select unsent rows ordered by `occurred_at` with `FOR UPDATE SKIP LOCKED` (batch 100, every 500 ms; `erp.events.relay.*`), publish each with **key = aggregate id**, wait for the broker's acknowledgement (`acks=all`, idempotent producer), set `sent_at`.
- **One relay at a time per service:** each run first takes a transaction-scoped Postgres advisory lock for its outbox table and skips the run if another instance holds it. So order per aggregate holds even with two instances; `SKIP LOCKED` is a second guard.
- A failed send ends the run (the row keeps `attempts` and `last_error`), so no later event overtakes it.
- Delivery is **at least once**. A crash between publish and `sent_at` re-sends the row, and consumers absorb that (§4).
- Order is kept per aggregate (same key → same partition). There is no order across aggregates.
- A publish failure increments `attempts` and keeps the row; the relay retries on the next run. Rows that keep failing show in the service's health and metrics.
- Sent rows are deleted after **7 days** (`erp.events.outbox-retention`). The outbox isn't an audit log; `audit_event` is.

### 4. Consumers
- Each consumer records `(consumer, event_id)` in its service's `processed_event` table (unique) **in the same transaction** as its change. A replayed or duplicated message finds the row and changes nothing.
- A failing message is retried **3 times** with backoff (1 s, 5 s, 30 s), then sent to **`<topic>.dlq`** with headers for the error, the consumer and the original offset, and the consumer moves on. DLQ messages are logged and counted; the alert and the admin view come in 2.10-N6 and 2.1-B5.
- Consumer group per service and purpose: `<service>.<purpose>` (e.g. `channel.ari-sync`).

### 5. Event format
```json
{
  "eventId": "0f8e…",            "type": "RoomStatusChanged",   "version": 1,
  "occurredAt": "2026-12-26T09:30:00Z",
  "aggregateType": "room",       "aggregateId": "4b1c…",
  "correlationId": "c-81f2…",
  "payload": { "roomId": "4b1c…", "from": "DIRTY", "to": "CLEAN" }
}
```
- **Ids and codes only, never personal data** (no names, phones, emails, ID numbers; ADR-004 §B.6). A consumer that needs more asks the owner's API.
- Money in paise as integers; times in UTC.
- One JSON Schema per event type and version: `services/<service>/src/main/resources/events/<topic>/<Type>.v<n>.json`. The producing service has a contract test that every event it writes matches its schema. The envelope itself is checked in `erp-events` (exact field list). The payload check needs a JSON Schema validator library, which is not approved yet (Q-220); it is added with the first producer (2.3-M2). A breaking change is a new version; producers send the old one until every consumer reads the new one. **No schema registry** for now.

### 6. Topics
- One topic per domain, created from `infra/kafka/topics.txt` by a one-shot init container. **Auto-create is off**, so a misspelt topic fails at once.
- First list: `rooms.events`, `reservations.events`, `inventory.events`, `rates.events`, `stays.events`, `billing.events`, `channel.events`, `leads.events`, each with a `.dlq` twin. More are added with the unit that first produces them.
- Partitions: **1 in dev**, 3 on servers. Retention: **7 days** (reporting rebuilds from the services' own data, never from Kafka).

### 7. Shared code
- Maven module **`services/erp-events`**, built with the services like `erp-security` (D-419): envelope, `OutboxWriter`, `OutboxRelay`, idempotent-consumer support with DLQ routing, Flyway SQL template, `erp.events.*` properties.
- Libraries: `spring-kafka` and Testcontainers Kafka (approved, D-344), versions from the Spring Boot BOM.
- Tests run against real Postgres and real Kafka (Testcontainers), including Kafka stopped mid-run.

## Consequences

- Every Wave 2+ service uses one tested pattern instead of writing its own; a producer is three lines in business code (build the event, `outboxWriter.write(...)`, commit).
- Kafka down means events are late, never lost; the business transaction still succeeds.
- Consumers must be written idempotently, always: the `processed_event` row is not optional.
- One more container on the PC (about 1 GB). It can be stopped when no service needs it; the outbox fills and drains later.
- Monitoring of consumer lag, unsent outbox rows and DLQ messages is a 2.10-N6 item (alerts) and a 2.1-B5 item (dashboard).

## Alternatives considered

- **Outbox + polling feeds, no Kafka** (ADR-004 D-2 option a): one less JVM, but rejected by Ashish (D-212).
- **Send to Kafka directly from business code:** loses events when Kafka is down or the transaction rolls back after the send. Rejected.
- **Debezium change-data-capture on the outbox:** no polling, but another heavy component (Kafka Connect) to run and secure. Not needed at this size; can replace the relay later without changing producers.
- **Schema registry (Avro/Protobuf):** stronger typing, another service to run. JSON Schema files with contract tests are enough for about a dozen services.
