package com.quantumclk.erp.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.json.JsonMapper;

/**
 * ADR-008 against real Postgres and real Kafka (2.1-A1 plan §5). The relay's own schedule is off here
 * ({@code erp.events.relay.enabled=false}); each test calls {@link OutboxRelay#relayOnce()} itself, except the
 * runner test.
 */
@Testcontainers
@SpringBootTest(classes = EventsIntegrationTest.TestApp.class, properties = {
        "erp.events.relay.enabled=false",
        "erp.events.consumer.backoff=100ms,100ms,100ms",
        "spring.kafka.consumer.auto-offset-reset=earliest",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:erp-events/outbox.sql,classpath:test-schema.sql"
})
class EventsIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.7");

    @Container
    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {
        @Bean NewTopic rooms() { return new NewTopic("rooms.events", 1, (short) 1); }
        @Bean NewTopic testEvents() { return new NewTopic("test.events", 1, (short) 1); }
        @Bean NewTopic testDlq() { return new NewTopic("test.events.dlq", 1, (short) 1); }
        @Bean FailingListener failingListener() { return new FailingListener(); }
    }

    /** Always fails: the message must end on test.events.dlq after 1 + 3 tries (ADR-008 §4). */
    static class FailingListener {
        final AtomicInteger calls = new AtomicInteger();

        @KafkaListener(topics = "test.events", groupId = "erp-events-test.failing")
        void on(String message) {
            calls.incrementAndGet();
            throw new IllegalStateException("cannot handle this event");
        }
    }

    static final JsonMapper json = JsonMapper.builder().build();

    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;
    @Autowired OutboxWriter writer;
    @Autowired OutboxRelay relay;
    @Autowired IdempotentConsumer consumer;
    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired FailingListener failing;

    TransactionTemplate tx;

    @BeforeEach
    void clean() {
        tx = new TransactionTemplate(txManager);
        jdbc.update("DELETE FROM outbox_event");
        jdbc.update("DELETE FROM processed_event");
        jdbc.update("DELETE FROM demo_room");
    }

    private static NewEvent roomEvent(String roomId, String to) {
        return new NewEvent("rooms.events", "room", roomId, "RoomStatusChanged", 1,
                Map.of("roomId", roomId, "to", to), "corr-" + to);
    }

    // 1. The change and its outbox row commit together; a rollback leaves neither.
    @Test
    void outboxRowCommitsWithTheChange() {
        tx.executeWithoutResult(s -> {
            jdbc.update("INSERT INTO demo_room(id, status) VALUES ('r1', 'CLEAN')");
            writer.write(roomEvent("r1", "CLEAN"));
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_event WHERE sent_at IS NULL", Integer.class)).isEqualTo(1);
    }

    @Test
    void rolledBackChangeLeavesNoOutboxRow() {
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            jdbc.update("INSERT INTO demo_room(id, status) VALUES ('r2', 'CLEAN')");
            writer.write(roomEvent("r2", "CLEAN"));
            throw new IllegalStateException("business rule failed");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_event", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM demo_room", Integer.class)).isZero();
    }

    @Test
    void writingOutsideATransactionIsRefused() {
        assertThatThrownBy(() -> writer.write(roomEvent("r3", "CLEAN")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("transaction");
    }

    // 2. The relay publishes in order per key, marks rows sent, and never sends a row twice.
    @Test
    void relayPublishesInOrderAndMarksRowsSent() {
        String room = "room-" + UUID.randomUUID();
        List<UUID> ids = new ArrayList<>();
        tx.executeWithoutResult(s -> {
            ids.add(writer.write(roomEvent(room, "DIRTY")));
            ids.add(writer.write(roomEvent(room, "CLEANING")));
            ids.add(writer.write(roomEvent(room, "CLEAN")));
        });

        assertThat(relay.relayOnce()).isEqualTo(3);
        assertThat(relay.relayOnce()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_event WHERE sent_at IS NULL", Integer.class)).isZero();

        List<ConsumerRecord<String, String>> got = readAll("rooms.events", room, 3);
        assertThat(got).extracting(ConsumerRecord::key).containsOnly(room);
        assertThat(got).extracting(r -> EventEnvelope.fromJson(json, r.value()).eventId()).containsExactlyElementsOf(ids);
        assertThat(got).extracting(r -> EventEnvelope.fromJson(json, r.value()).payload().get("to").asString())
                .containsExactly("DIRTY", "CLEANING", "CLEAN");
    }

    @Test
    void rowsLockedByAnotherRelayAreSkipped() throws Exception {
        tx.executeWithoutResult(s -> writer.write(roomEvent("r-locked", "CLEAN")));
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> tx.executeWithoutResult(s -> {
            jdbc.queryForList("SELECT id FROM outbox_event FOR UPDATE");
            locked.countDown();
            try { release.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }));
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

        assertThat(relay.relayOnce()).isZero();

        release.countDown();
        holder.get(10, TimeUnit.SECONDS);
        assertThat(relay.relayOnce()).isEqualTo(1);
    }

    // 3. Kafka unreachable: rows wait with the error recorded; the next relay run sends them, nothing lost.
    @Test
    void kafkaDownKeepsRowsAndTheyAreSentLater() {
        tx.executeWithoutResult(s -> writer.write(roomEvent("r-down", "CLEAN")));
        KafkaTemplate<String, String> unreachable = new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "127.0.0.1:1",
                ProducerConfig.MAX_BLOCK_MS_CONFIG, 1000,
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class)));
        OutboxRelay down = relay.withKafka(unreachable);

        assertThat(down.relayOnce()).isZero();
        Map<String, Object> row = jdbc.queryForMap("SELECT sent_at, attempts, last_error FROM outbox_event");
        assertThat(row.get("sent_at")).isNull();
        assertThat(row.get("attempts")).isEqualTo(1);
        assertThat((String) row.get("last_error")).isNotBlank();

        assertThat(relay.relayOnce()).isEqualTo(1);
        assertThat(readAll("rooms.events", "r-down", 1)).hasSize(1);
    }

    // 4. The same event handled twice changes things once.
    @Test
    void duplicateEventIsAppliedOnce() {
        EventEnvelope e = new EventEnvelope(UUID.randomUUID(), "RoomStatusChanged", 1, Instant.now(), "room", "r4",
                "corr", json.valueToTree(Map.of("to", "CLEAN")));
        AtomicInteger applied = new AtomicInteger();

        assertThat(consumer.handleOnce("pms.test", e, applied::incrementAndGet)).isTrue();
        assertThat(consumer.handleOnce("pms.test", e, applied::incrementAndGet)).isFalse();
        assertThat(applied.get()).isEqualTo(1);
        // Another consumer of the same event is independent.
        assertThat(consumer.handleOnce("billing.test", e, applied::incrementAndGet)).isTrue();
        assertThat(applied.get()).isEqualTo(2);
    }

    @Test
    void failedWorkDoesNotMarkTheEventProcessed() {
        EventEnvelope e = new EventEnvelope(UUID.randomUUID(), "RoomStatusChanged", 1, Instant.now(), "room", "r5",
                "corr", json.valueToTree(Map.of("to", "CLEAN")));
        assertThatThrownBy(() -> consumer.handleOnce("pms.test", e, () -> { throw new IllegalStateException("boom"); }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_event", Integer.class)).isZero();
    }

    // 5. A message that always fails goes to <topic>.dlq after 1 + 3 tries, with the error in a header.
    @Test
    void poisonMessageEndsOnTheDeadLetterTopic() throws Exception {
        String key = "poison-" + UUID.randomUUID();
        kafka.send("test.events", key, "{\"not\":\"handled\"}").get(10, TimeUnit.SECONDS);

        List<ConsumerRecord<String, String>> dead = readAll("test.events.dlq", key, 1);
        assertThat(dead).hasSize(1);
        assertThat(dead.getFirst().value()).isEqualTo("{\"not\":\"handled\"}");
        assertThat(new String(dead.getFirst().headers().lastHeader("kafka_dlt-exception-message").value(), StandardCharsets.UTF_8))
                .contains("cannot handle this event");
        assertThat(failing.calls.get()).isGreaterThanOrEqualTo(4);
    }

    // 6. The envelope carries exactly the ADR-008 §5 fields.
    @Test
    void envelopeHasExactlyTheAgreedFields() {
        tx.executeWithoutResult(s -> writer.write(roomEvent("r6", "CLEAN")));
        relay.relayOnce();
        String value = readAll("rooms.events", "r6", 1).getFirst().value();

        assertThat(json.readTree(value).propertyNames()).containsExactlyInAnyOrder(
                "eventId", "type", "version", "occurredAt", "aggregateType", "aggregateId", "correlationId", "payload");
        EventEnvelope e = EventEnvelope.fromJson(json, value);
        assertThat(e.type()).isEqualTo("RoomStatusChanged");
        assertThat(e.version()).isEqualTo(1);
        assertThat(e.aggregateType()).isEqualTo("room");
        assertThat(e.correlationId()).isEqualTo("corr-CLEAN");
        assertThat(value).contains("\"occurredAt\":\"20"); // ISO-8601 text, not a number
    }

    // 7. Sent rows older than the retention are deleted; unsent and recent rows stay.
    @Test
    void cleanupDeletesOnlyOldSentRows() {
        tx.executeWithoutResult(s -> {
            writer.write(roomEvent("old", "CLEAN"));
            writer.write(roomEvent("recent", "CLEAN"));
            writer.write(roomEvent("unsent", "CLEAN"));
        });
        jdbc.update("UPDATE outbox_event SET sent_at = now() - interval '8 days' WHERE aggregate_id = 'old'");
        jdbc.update("UPDATE outbox_event SET sent_at = now() - interval '1 day' WHERE aggregate_id = 'recent'");

        assertThat(relay.deleteSentBefore(Instant.now().minus(Duration.ofDays(7)))).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT aggregate_id FROM outbox_event ORDER BY aggregate_id", String.class))
                .containsExactly("recent", "unsent");
    }

    // The scheduled runner sends without anyone calling relayOnce().
    @Test
    void runnerSendsOnItsOwn() throws Exception {
        tx.executeWithoutResult(s -> writer.write(roomEvent("r-runner", "CLEAN")));
        OutboxRelayRunner runner = new OutboxRelayRunner(relay, Duration.ofMillis(100), Duration.ofDays(7));
        runner.start();
        try {
            long deadline = System.currentTimeMillis() + 10_000;
            while (System.currentTimeMillis() < deadline
                    && jdbc.queryForObject("SELECT count(*) FROM outbox_event WHERE sent_at IS NULL", Integer.class) > 0) {
                Thread.sleep(100);
            }
        } finally {
            runner.stop();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_event WHERE sent_at IS NULL", Integer.class)).isZero();
        assertThat(runner.isRunning()).isFalse();
    }

    /** Reads the topic from the start and returns the records with this key (waits up to 20 s for {@code expected}). */
    private List<ConsumerRecord<String, String>> readAll(String topic, String key, int expected) {
        List<ConsumerRecord<String, String>> out = new ArrayList<>();
        try (KafkaConsumer<String, String> c = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "reader-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
            c.subscribe(List.of(topic));
            long deadline = System.currentTimeMillis() + 20_000;
            while (out.size() < expected && System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> r : c.poll(Duration.ofMillis(500))) {
                    if (key.equals(r.key())) out.add(r);
                }
            }
        }
        return out;
    }
}
