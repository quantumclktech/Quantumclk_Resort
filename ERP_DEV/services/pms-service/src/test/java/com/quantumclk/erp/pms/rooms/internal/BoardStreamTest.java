package com.quantumclk.erp.pms.rooms.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.quantumclk.erp.pms.TestSupport;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The live board feed (2.3-M5 plan §3.2, §4 test 2; D-479): server-sent events over a real HTTP connection, sent only
 * after commit, built with each subscriber's own permissions, ending with the token.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "erp.pms.stream.ping=PT1S")
@Import(TestSupport.class)
class BoardStreamTest {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final String[] BOARD = {"rooms.read", "rooms.configure", "housekeeping.tasks_complete", "housekeeping.inspect", "rooms.block"};

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationEventPublisher events;
    @Autowired TransactionTemplate tx;

    final HttpClient http = HttpClient.newHttpClient();
    final List<Stream<String>> open = new ArrayList<>();

    /** One SSE message: its event name and its data line. */
    record Message(String event, String data) {
        JsonNode json() {
            return JSON.readTree(data);
        }
    }

    /** An open stream; messages arrive on a background thread. */
    final class Feed {
        final BlockingQueue<Message> messages = new LinkedBlockingQueue<>();
        volatile boolean ended;

        Message next(Predicate<Message> wanted, long seconds) throws InterruptedException {
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
            while (System.nanoTime() < until) {
                Message m = messages.poll(100, TimeUnit.MILLISECONDS);
                if (m != null && wanted.test(m)) return m;
            }
            return null;
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        for (String t : List.of("rooms.room_block", "rooms.room_status_history", "rooms.room_feature_link", "rooms.room", "rooms.room_feature",
                "rooms.room_zone", "rooms.room_type", "rooms.room_category", "pms.outbox_event", "pms.idempotency_key")) {
            if (t.equals("rooms.room_status_history")) jdbc.execute("ALTER TABLE rooms.room_status_history DISABLE TRIGGER USER");
            jdbc.update("DELETE FROM " + t);
            if (t.equals("rooms.room_status_history")) jdbc.execute("ALTER TABLE rooms.room_status_history ENABLE TRIGGER USER");
        }
        jdbc.update("UPDATE rooms.room_setting SET inspection_required = true");
        HttpResponse<String> r = send("POST", "/api/v1/rooms/setup", TestSupport.staff("ADMIN", "rooms.read", "rooms.configure"),
                JSON.writeValueAsString(com.quantumclk.erp.pms.RoomSetupFixture.fiveRooms()), true);
        assertThat(r.statusCode()).isEqualTo(201);
    }

    @AfterEach
    void close() {
        open.forEach(Stream::close);
    }

    String id(String number) {
        return jdbc.queryForObject("SELECT id::text FROM rooms.room WHERE number = ?", String.class, number);
    }

    HttpResponse<String> send(String method, String path, String token, String body, boolean idempotent) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body));
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (idempotent) b.header("Idempotency-Key", UUID.randomUUID().toString());
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> change(String token, String number, String to) throws Exception {
        int version = jdbc.queryForObject("SELECT status_version FROM rooms.room WHERE number = ?", Integer.class, number);
        return send("POST", "/api/v1/rooms/" + id(number) + "/status", token,
                JSON.writeValueAsString(Map.of("dimension", "HOUSEKEEPING", "to", to, "expectedVersion", version)), false);
    }

    /** Opens the stream and waits for its {@code ready} message. */
    Feed feed(String token) throws Exception {
        HttpResponse<Stream<String>> r = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/rooms/stream"))
                .header("Authorization", "Bearer " + token).header("Accept", "text/event-stream").GET().build(),
                HttpResponse.BodyHandlers.ofLines());
        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(r.headers().firstValue("Content-Type").orElse("")).startsWith("text/event-stream");
        open.add(r.body());
        Feed f = new Feed();
        Thread.ofVirtual().start(() -> {
            String event = "message";
            StringBuilder data = new StringBuilder();
            try {
                for (String line : (Iterable<String>) r.body()::iterator) {
                    if (line.startsWith("event:")) event = line.substring(6).strip();
                    else if (line.startsWith("data:")) data.append(line.substring(5).strip());
                    else if (line.isEmpty()) {
                        f.messages.add(new Message(event, data.toString()));
                        event = "message";
                        data.setLength(0);
                    }
                }
            } catch (RuntimeException closed) {
                // the test closed the stream
            }
            f.ended = true;
        });
        assertThat(f.next(m -> m.event().equals("ready"), 5)).as("ready message").isNotNull();
        return f;
    }

    static Predicate<Message> room(String number) {
        return m -> m.event().equals("room") && m.data().contains("\"number\":\"" + number + "\"");
    }

    @Test
    void aStatusChangeReachesTheBoardWithTheSubscribersOwnAllowedChanges() throws Exception {
        Feed supervisor = feed(TestSupport.staff("HOUSEKEEPING_SUPERVISOR", "rooms.read", "housekeeping.inspect"));
        Feed viewer = feed(TestSupport.staff("MANAGER", "rooms.read"));
        String admin = TestSupport.staff("ADMIN", BOARD);
        assertThat(change(admin, "101", "CLEANING").statusCode()).isEqualTo(200);
        assertThat(change(admin, "101", "CLEAN").statusCode()).isEqualTo(200);

        Message s = supervisor.next(room("101").and(m -> m.data().contains("\"housekeeping\":\"CLEAN\"")), 5);
        assertThat(s).isNotNull();
        assertThat(s.json().get("roomStatus").asString()).isEqualTo("VC");
        assertThat(s.json().get("allowedChanges").toString()).contains("INSPECTED");
        Message v = viewer.next(room("101").and(m -> m.data().contains("\"housekeeping\":\"CLEAN\"")), 5);
        assertThat(v).isNotNull();
        assertThat(v.json().get("allowedChanges").size()).isZero();
    }

    @Test
    void aRolledBackChangeSendsNothing() throws Exception {
        Feed board = feed(TestSupport.staff("MANAGER", "rooms.read"));
        tx.executeWithoutResult(status -> {
            events.publishEvent(new RoomChanged(UUID.fromString(id("102"))));
            status.setRollbackOnly();
        });
        tx.executeWithoutResult(status -> events.publishEvent(new RoomChanged(UUID.fromString(id("103")))));
        Message first = board.next(m -> m.event().equals("room"), 5);
        assertThat(first).isNotNull();
        assertThat(first.data()).contains("\"number\":\"103\"");
        assertThat(board.next(room("102"), 2)).isNull();
    }

    @Test
    void pingsKeepTheConnectionOpen() throws Exception {
        Feed board = feed(TestSupport.staff("MANAGER", "rooms.read"));
        assertThat(board.next(m -> m.event().equals("ping"), 4)).isNotNull();
    }

    @Test
    void aHousekeeperGetsOnlyThePhoneFields() throws Exception {
        Feed phone = feed(TestSupport.staff("HOUSEKEEPER", "housekeeping.tasks_read_own", "housekeeping.tasks_complete"));
        assertThat(change(TestSupport.staff("ADMIN", BOARD), "101", "CLEANING").statusCode()).isEqualTo(200);
        Message m = phone.next(room("101"), 5);
        assertThat(m).isNotNull();
        JsonNode j = m.json();
        assertThat(j.get("housekeeping").asString()).isEqualTo("CLEANING");
        assertThat(j.get("listed").asBoolean()).isTrue();
        assertThat(j.has("allowedChanges")).isFalse();
        assertThat(j.has("roomStatus")).isFalse();
        assertThat(j.has("nextBlock")).isFalse();

        assertThat(change(TestSupport.staff("ADMIN", BOARD), "101", "CLEAN").statusCode()).isEqualTo(200);
        Message done = phone.next(room("101").and(x -> x.data().contains("\"listed\":false")), 5);
        assertThat(done).as("a clean room leaves the phone list").isNotNull();
    }

    @Test
    void aNewBlockAndAnArchiveReachTheBoard() throws Exception {
        Feed board = feed(TestSupport.staff("MANAGER", "rooms.read"));
        String admin = TestSupport.staff("ADMIN", BOARD);
        LocalDate tomorrow = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1);
        HttpResponse<String> b = send("POST", "/api/v1/room-blocks", admin, JSON.writeValueAsString(Map.of("roomId", id("102"),
                "kind", "OOO", "from", tomorrow.toString(), "to", tomorrow.plusDays(1).toString(), "reasonCode", "MAINTENANCE")), true);
        assertThat(b.statusCode()).isEqualTo(201);
        Message m = board.next(room("102").and(x -> x.data().contains("nextBlock")), 5);
        assertThat(m).isNotNull();
        assertThat(m.json().get("nextBlock").get("from").asString()).isEqualTo(tomorrow.toString());

        assertThat(send("POST", "/api/v1/rooms/" + id("103") + "/archive", admin, "{\"reason\":\"test\"}", false).statusCode()).isEqualTo(200);
        Message gone = board.next(x -> x.event().equals("removed"), 5);
        assertThat(gone).isNotNull();
        assertThat(gone.json().get("id").asString()).isEqualTo(id("103"));
    }

    @Test
    void theStreamEndsWhenTheTokenExpires() throws Exception {
        Feed board = feed(TestSupport.staffAs("auth0|expiring", 3, "MANAGER", "rooms.read"));
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!board.ended && System.nanoTime() < until) Thread.sleep(100);
        assertThat(board.ended).as("stream closed at token expiry").isTrue();
    }

    @Test
    void aSixthStreamClosesTheUsersOldest() throws Exception {
        String sub = "auth0|many-tabs-" + UUID.randomUUID();
        List<Feed> feeds = new ArrayList<>();
        for (int i = 0; i < 6; i++) feeds.add(feed(TestSupport.staffAs(sub, 300, "MANAGER", "rooms.read")));
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!feeds.getFirst().ended && System.nanoTime() < until) Thread.sleep(100);
        assertThat(feeds.getFirst().ended).isTrue();
        assertThat(feeds.subList(1, 6)).allSatisfy(f -> assertThat(f.ended).isFalse());
    }

    @Test
    void theStreamNeedsATokenAndAPermission() throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/rooms/stream")).GET();
        assertThat(http.send(b.build(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);
        assertThat(http.send(b.header("Authorization", "Bearer " + TestSupport.staff("SALES_EXECUTIVE", "leads.read_queue")).build(),
                HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(403);
    }
}
