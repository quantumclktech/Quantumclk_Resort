# erp-events

Events between services (2.1-A1, [ADR-008](../../docs/02-architecture/adr/ADR-008-events-kafka-outbox.md), D-459). A service that adds this module, has a DataSource and Kafka gets everything below wired by `ErpEventsAutoConfiguration`.

## What it holds
| Class | What |
|---|---|
| `OutboxWriter` | `write(NewEvent)` inserts into `outbox_event` **inside the caller's transaction** (refused outside one). Business code never calls Kafka |
| `OutboxRelay` | One run: relay lock (advisory, one relay per service at a time) → unsent rows in write order, `FOR UPDATE SKIP LOCKED` → send with key = aggregate id, wait for the ack → `sent_at`. A failure records `attempts` / `last_error` and ends the run, so nothing overtakes it |
| `OutboxRelayRunner` | Runs the relay every `erp.events.relay.interval`, deletes sent rows older than `erp.events.outbox-retention` hourly |
| `IdempotentConsumer` | `handleOnce(consumer, event, work)`: `processed_event` row + the work in one transaction; a repeat returns `false` and changes nothing |
| `DeadLetters` | Error handler Boot applies to every `@KafkaListener`: retries with `erp.events.consumer.backoff`, then `<topic>.dlq` with the `kafka_dlt-*` headers |
| `EventEnvelope`, `NewEvent` | The ADR-008 §5 JSON (`eventId`, `type`, `version`, `occurredAt`, `aggregateType`, `aggregateId`, `correlationId`, `payload`) |
| `erp-events/outbox.sql` | The two tables; copy into the service's Flyway migrations |

## Use it in a service
1. Dependency `com.quantumclk.erp:erp-events:0.1.0-SNAPSHOT`; build with `./mvnw -pl <service> -am verify`.
2. Copy `src/main/resources/erp-events/outbox.sql` into a Flyway migration (with a schema prefix if the service uses one, then set `erp.events.schema`).
3. `spring.kafka.bootstrap-servers=${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}`.
4. Producer: in the business transaction, `outboxWriter.write(new NewEvent("rooms.events", "room", roomId, "RoomStatusChanged", 1, payload, correlationId))`. Payload: ids and codes only.
5. Consumer: `@KafkaListener(topics = "rooms.events", groupId = "<service>.<purpose>")`, parse with `EventEnvelope.fromJson`, then `idempotentConsumer.handleOnce("<service>.<purpose>", event, () -> ...)`.
6. A new topic goes into `ERP_DEV/infra/kafka/topics.txt` (auto-create is off).

## Settings (`erp.events.*`)
| Property | Default |
|---|---|
| `schema` | empty (tables in the default schema) |
| `relay.enabled` / `relay.interval` / `relay.batch-size` / `relay.send-timeout` | `true` / `500ms` / `100` / `10s` |
| `outbox-retention` | `7d` |
| `consumer.backoff` | `1s,5s,30s` (then `.dlq`) |

## Build and test
From `ERP_DEV/services`: `./mvnw -pl erp-events verify` (CI job `service (erp-events)`). The tests start Postgres 18.7 and Kafka 4.4.0 with Testcontainers (Docker needed); about 20 s. Expected: `Tests run: 12, Failures: 0, Errors: 0`. One `LoggingProducerListener … Exception thrown when sending` line is expected: it is the Kafka-down test.
