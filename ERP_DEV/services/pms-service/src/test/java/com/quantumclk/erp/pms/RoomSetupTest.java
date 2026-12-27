package com.quantumclk.erp.pms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.quantumclk.erp.pms.rooms.RoomUsageCheck;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Room master API (2.3-M2 slice 2, plan §3.1–§3.5, §4 tests 2–7): the guided setup save, bulk add, edit, archive and
 * restore, the archive guard, audit and the RoomTypeCapacityChanged event.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestSupport.class, RoomSetupTest.Guard.class})
class RoomSetupTest {

    static final String ADMIN = TestSupport.staff("ADMIN", "rooms.read", "rooms.configure");
    static final String MANAGER = TestSupport.staff("MANAGER", "rooms.read");
    static final JsonMapper JSON = JsonMapper.builder().build();

    /** An archive guard that refuses rooms whose notes say "in use" (stands in for future stays, OTA mapping, CMS). */
    @TestConfiguration
    static class Guard {
        @Bean
        RoomUsageCheck notesGuard(JdbcTemplate jdbc) {
            return roomId -> {
                String notes = jdbc.queryForObject("SELECT notes FROM rooms.room WHERE id = ?", String.class, roomId);
                return notes != null && notes.contains("in use") ? Optional.of("Room has a future stay (test guard)") : Optional.empty();
            };
        }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void empty() {
        jdbc.update("DELETE FROM rooms.room_block");   // 2.3-M4
        jdbc.execute("ALTER TABLE rooms.room_status_history DISABLE TRIGGER USER");
        jdbc.update("DELETE FROM rooms.room_status_history");
        jdbc.execute("ALTER TABLE rooms.room_status_history ENABLE TRIGGER USER");
        jdbc.update("DELETE FROM rooms.room_feature_link");
        jdbc.update("DELETE FROM rooms.room");
        jdbc.update("DELETE FROM rooms.room_feature");
        jdbc.update("DELETE FROM rooms.room_zone");
        jdbc.update("DELETE FROM rooms.room_type");
        jdbc.update("DELETE FROM rooms.room_category");
        jdbc.update("DELETE FROM pms.outbox_event");
        jdbc.update("DELETE FROM pms.idempotency_key");
    }

    // ---------- the guided setup save ----------

    static Map<String, Object> setup(List<Map<String, Object>> rooms) {
        return Map.of(
                "categories", List.of(Map.of("ref", "c1", "name", "Premium"), Map.of("ref", "c2", "name", "Wooden Cottage")),
                "types", List.of(
                        type("t1", "Premium Queen", "c1", 2, 3, 14),
                        type("t2", "Wooden Cottage", "c2", 2, 3, 12)),
                "zones", List.of(Map.of("ref", "z1", "name", "Main building"), Map.of("ref", "z2", "name", "Cottage zone")),
                "features", List.of(Map.of("ref", "f1", "name", "Garden view")),
                "rooms", rooms);
    }

    static Map<String, Object> type(String ref, String name, String categoryRef, int base, int max, int planned) {
        return Map.of("ref", ref, "name", name, "categoryRef", categoryRef, "bedConfig", "1 queen", "baseOccupancy", base,
                "maxAdults", 2, "maxChildren", 1, "maxOccupancy", max, "extraBedAllowed", true, "plannedRooms", planned);
    }

    static Map<String, Object> room(String number, String typeRef, String zoneRef, String... featureRefs) {
        return Map.of("number", number, "typeRef", typeRef, "zoneRef", zoneRef, "floor", "1", "featureRefs", List.of(featureRefs));
    }

    static List<Map<String, Object>> twoTypesFiveRooms() {
        return List.of(room("101", "t1", "z1", "f1"), room("102", "t1", "z1"), room("103", "t1", "z1"),
                room("C1", "t2", "z2"), room("C2", "t2", "z2", "f1"));
    }

    ResultActions saveSetup(Object body, UUID key) throws Exception {
        var req = post("/api/v1/rooms/setup").header("Authorization", "Bearer " + ADMIN)
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
        if (key != null) req.header("Idempotency-Key", key.toString());
        return mvc.perform(req);
    }

    @Test
    void setupStatusSaysEmptyAtFirst() throws Exception {
        mvc.perform(get("/api/v1/rooms/setup-status").header("Authorization", "Bearer " + MANAGER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.empty").value(true))
                .andExpect(jsonPath("$.rooms").value(0));
    }

    @Test
    void setupSavesEverythingWithAuditAndOneEventPerType() throws Exception {
        saveSetup(setup(twoTypesFiveRooms()), UUID.randomUUID())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categories").value(2))
                .andExpect(jsonPath("$.types").value(2))
                .andExpect(jsonPath("$.zones").value(2))
                .andExpect(jsonPath("$.features").value(1))
                .andExpect(jsonPath("$.rooms").value(5));

        mvc.perform(get("/api/v1/rooms").header("Authorization", "Bearer " + MANAGER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[0].number").value("101"))
                .andExpect(jsonPath("$[0].roomTypeName").value("Premium Queen"))
                .andExpect(jsonPath("$[0].zoneName").value("Main building"))
                .andExpect(jsonPath("$[0].features[0].name").value("Garden view"));
        mvc.perform(get("/api/v1/rooms/setup-status").header("Authorization", "Bearer " + MANAGER))
                .andExpect(jsonPath("$.empty").value(false))
                .andExpect(jsonPath("$.rooms").value(5))
                .andExpect(jsonPath("$.types[?(@.name == 'Premium Queen')].activeRooms").value(3))
                .andExpect(jsonPath("$.types[?(@.name == 'Premium Queen')].plannedRooms").value(14));
        mvc.perform(get("/api/v1/room-types").header("Authorization", "Bearer " + MANAGER))
                .andExpect(jsonPath("$[?(@.name == 'Premium Queen')].code").value("PREMIUM_QUEEN"));

        assertThat(jdbc.queryForList("SELECT action FROM pms.audit_event", String.class)).contains("ROOM_SETUP_COMPLETED");
        List<JsonNode> events = capacityEvents();
        assertThat(events).hasSize(2);
        assertThat(events).extracting(e -> e.get("activeRooms").asInt()).containsExactlyInAnyOrder(3, 2);
    }

    @Test
    void anInvalidPartSavesNothing() throws Exception {
        Map<String, Object> bad = new java.util.HashMap<>(setup(twoTypesFiveRooms()));
        bad.put("types", List.of(type("t1", "Premium Queen", "c1", 3, 2, 14), type("t2", "Wooden Cottage", "c2", 2, 3, 12)));
        saveSetup(bad, UUID.randomUUID())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields['types[0].maxOccupancy']").exists());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms.room_type", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pms.outbox_event", Integer.class)).isZero();
    }

    @Test
    void anUnknownZoneSavesNothing() throws Exception {
        saveSetup(setup(List.of(room("101", "t1", "z9"))), UUID.randomUUID())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields['rooms[0].zoneRef']").exists());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms.room_category", Integer.class)).isZero();
    }

    @Test
    void duplicateNumbersInTheSetupAreRefusedCaseInsensitive() throws Exception {
        saveSetup(setup(List.of(room("C1", "t2", "z2"), room("c1", "t2", "z2"))), UUID.randomUUID())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_NUMBER"))
                .andExpect(jsonPath("$.fields.c1").value("DUPLICATE_IN_BATCH"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms.room", Integer.class)).isZero();
    }

    @Test
    void theSameKeyTwiceSavesOnceAndADifferentBodyIsRefused() throws Exception {
        UUID key = UUID.randomUUID();
        saveSetup(setup(twoTypesFiveRooms()), key).andExpect(status().isCreated());
        saveSetup(setup(twoTypesFiveRooms()), key).andExpect(status().isCreated()).andExpect(jsonPath("$.rooms").value(5));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms.room", Integer.class)).isEqualTo(5);
        saveSetup(setup(List.of(room("201", "t1", "z1"))), key)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_MISMATCH"));
    }

    @Test
    void setupNeedsAnIdempotencyKeyAndRunsOnlyOnAnEmptyResort() throws Exception {
        saveSetup(setup(twoTypesFiveRooms()), null).andExpect(status().isBadRequest());
        saveSetup(setup(twoTypesFiveRooms()), UUID.randomUUID()).andExpect(status().isCreated());
        saveSetup(setup(List.of(room("201", "t1", "z1"))), UUID.randomUUID())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SETUP_DONE"));
    }

    // ---------- bulk add ----------

    Map<String, String> ids() {
        Map<String, String> m = new java.util.HashMap<>();
        jdbc.queryForList("SELECT id::text, name FROM rooms.room_type").forEach(r -> m.put((String) r.get("name"), (String) r.get("id")));
        jdbc.queryForList("SELECT id::text, name FROM rooms.room_zone").forEach(r -> m.put((String) r.get("name"), (String) r.get("id")));
        jdbc.queryForList("SELECT id::text, name FROM rooms.room_feature").forEach(r -> m.put((String) r.get("name"), (String) r.get("id")));
        return m;
    }

    ResultActions bulk(List<String> numbers, boolean dryRun) throws Exception {
        Map<String, String> id = ids();
        Map<String, Object> body = Map.of("roomTypeId", id.get("Wooden Cottage"), "zoneId", id.get("Cottage zone"), "floor", "G",
                "featureIds", List.of(id.get("Garden view")), "numbers", numbers);
        return mvc.perform(post("/api/v1/rooms/bulk" + (dryRun ? "?dryRun=true" : "")).header("Authorization", "Bearer " + ADMIN)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body)));
    }

    @Test
    void dryRunListsEveryProblemAndSavesNothing() throws Exception {
        saveSetup(setup(twoTypesFiveRooms()), UUID.randomUUID()).andExpect(status().isCreated());
        bulk(List.of("C3", "c3", "c1", "bad number!", "C4"), true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.problems[?(@.number == 'c3')].reason").value("DUPLICATE_IN_BATCH"))
                .andExpect(jsonPath("$.problems[?(@.number == 'c1')].reason").value("EXISTS"))
                .andExpect(jsonPath("$.problems[?(@.number == 'bad number!')].reason").value("INVALID"))
                .andExpect(jsonPath("$.problems", hasSize(3)));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms.room", Integer.class)).isEqualTo(5);
    }

    @Test
    void bulkAddSavesTheBatchAndSendsTheNewCount() throws Exception {
        saveSetup(setup(twoTypesFiveRooms()), UUID.randomUUID()).andExpect(status().isCreated());
        jdbc.update("DELETE FROM pms.outbox_event");
        bulk(List.of("C3", "C4", "C5"), false).andExpect(status().isCreated()).andExpect(jsonPath("$.created").value(3));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms.room r JOIN rooms.room_feature_link l ON l.room_id = r.id WHERE r.number = 'C4'", Integer.class))
                .isEqualTo(1);
        assertThat(capacityEvents()).singleElement().satisfies(e -> assertThat(e.get("activeRooms").asInt()).isEqualTo(5));
        bulk(List.of("C6", "C1"), false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_NUMBER"))
                .andExpect(jsonPath("$.fields.C1").value("EXISTS"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms.room WHERE number = 'C6'", Integer.class)).isZero();
    }

    @Test
    void atMost200RoomsPerRequest() throws Exception {
        saveSetup(setup(twoTypesFiveRooms()), UUID.randomUUID()).andExpect(status().isCreated());
        List<String> many = IntStream.rangeClosed(1, 201).mapToObj(i -> "X" + i).toList();
        bulk(many, false).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TOO_MANY_ROOMS"));
    }

    // ---------- edit, archive, restore ----------

    Map<String, Object> roomRow(String number) {
        return jdbc.queryForMap("SELECT id::text AS id, version, room_type_id::text AS type, zone_id::text AS zone FROM rooms.room WHERE number = ?", number);
    }

    @Test
    void editingWithAStaleVersionIsRefused() throws Exception {
        saveSetup(setup(twoTypesFiveRooms()), UUID.randomUUID()).andExpect(status().isCreated());
        Map<String, Object> r = roomRow("101");
        Map<String, Object> body = new java.util.HashMap<>(Map.of("number", "101A", "roomTypeId", r.get("type"), "zoneId", r.get("zone"),
                "floor", "2", "featureIds", List.of(), "accessible", true, "notes", "near the lift", "version", r.get("version")));
        mvc.perform(put("/api/v1/rooms/" + r.get("id")).header("Authorization", "Bearer " + ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value("101A"))
                .andExpect(jsonPath("$.accessible").value(true));
        mvc.perform(put("/api/v1/rooms/" + r.get("id")).header("Authorization", "Bearer " + ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pms.audit_event WHERE action = 'ROOM_UPDATED' AND before_json->>'number' = '101'", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void aTypeWithActiveRoomsCannotBeArchived() throws Exception {
        saveSetup(setup(twoTypesFiveRooms()), UUID.randomUUID()).andExpect(status().isCreated());
        mvc.perform(post("/api/v1/room-types/" + ids().get("Wooden Cottage") + "/archive").header("Authorization", "Bearer " + ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"renovation\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IN_USE"))
                .andExpect(jsonPath("$.message", containsString("2 rooms")));
    }

    @Test
    void archiveAndRestoreChangeTheCountAndTheGuardCanRefuse() throws Exception {
        saveSetup(setup(twoTypesFiveRooms()), UUID.randomUUID()).andExpect(status().isCreated());
        jdbc.update("DELETE FROM pms.outbox_event");
        String c1 = (String) roomRow("C1").get("id");
        mvc.perform(post("/api/v1/rooms/" + c1 + "/archive").header("Authorization", "Bearer " + ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());   // a reason is required
        mvc.perform(post("/api/v1/rooms/" + c1 + "/archive").header("Authorization", "Bearer " + ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"merged into C2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
        mvc.perform(post("/api/v1/rooms/" + c1 + "/restore").header("Authorization", "Bearer " + ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"mistake\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        assertThat(capacityEvents()).extracting(e -> e.get("activeRooms").asInt()).containsExactly(1, 2);

        String c2 = (String) roomRow("C2").get("id");
        jdbc.update("UPDATE rooms.room SET notes = 'in use' WHERE id = ?::uuid", c2);
        mvc.perform(post("/api/v1/rooms/" + c2 + "/archive").header("Authorization", "Bearer " + ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"closing\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IN_USE"))
                .andExpect(jsonPath("$.message", containsString("future stay")));
    }

    @Test
    void zonesAreAManagedListAndOneInUseCannotBeArchived() throws Exception {
        saveSetup(setup(twoTypesFiveRooms()), UUID.randomUUID()).andExpect(status().isCreated());
        mvc.perform(post("/api/v1/room-zones").header("Authorization", "Bearer " + ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Pool side\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("POOL_SIDE"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mvc.perform(get("/api/v1/room-zones").header("Authorization", "Bearer " + MANAGER))
                .andExpect(jsonPath("$", hasSize(3)));
        mvc.perform(post("/api/v1/room-zones/" + ids().get("Cottage zone") + "/archive").header("Authorization", "Bearer " + ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IN_USE"));
    }

    @Test
    void aManagerCanLookButNotChange() throws Exception {
        mvc.perform(post("/api/v1/room-zones").header("Authorization", "Bearer " + MANAGER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Pool side\"}"))
                .andExpect(status().isForbidden());
    }

    // ---------- events ----------

    List<JsonNode> capacityEvents() {
        List<JsonNode> out = new ArrayList<>();
        for (String p : jdbc.queryForList("SELECT payload::text FROM pms.outbox_event WHERE type = 'RoomTypeCapacityChanged' ORDER BY seq", String.class)) {
            out.add(JSON.readTree(p));
        }
        return out;
    }
}
