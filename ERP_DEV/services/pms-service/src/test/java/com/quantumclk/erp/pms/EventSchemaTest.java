package com.quantumclk.erp.pms;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Payload contract (ADR-008 §5, Q-220 / D-466): every event pms-service writes matches its schema file
 * {@code events/<topic>/<Type>.v<n>.json}; a payload missing a field does not.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSupport.class)
class EventSchemaTest {

    static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void empty() {
        jdbc.update("DELETE FROM rooms.room_block");   // 2.3-M4
        jdbc.execute("ALTER TABLE rooms.room_status_history DISABLE TRIGGER USER");
        jdbc.update("DELETE FROM rooms.room_status_history");
        jdbc.execute("ALTER TABLE rooms.room_status_history ENABLE TRIGGER USER");
        for (String t : List.of("rooms.room_feature_link", "rooms.room", "rooms.room_feature", "rooms.room_zone", "rooms.room_type",
                "rooms.room_category", "pms.outbox_event", "pms.idempotency_key")) {
            jdbc.update("DELETE FROM " + t);
        }
    }

    static Schema schema(String topic, String type, int version) throws Exception {
        try (InputStream in = EventSchemaTest.class.getResourceAsStream("/events/" + topic + "/" + type + ".v" + version + ".json")) {
            assertThat(in).as("schema file for " + type + " v" + version).isNotNull();
            return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(in);
        }
    }

    @Test
    void everyWrittenEventMatchesItsSchema() throws Exception {
        mvc.perform(post("/api/v1/rooms/setup").header("Authorization", "Bearer " + RoomSetupTest.ADMIN)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(RoomSetupTest.setup(RoomSetupTest.twoTypesFiveRooms()))))
                .andExpect(status().isCreated());
        var rows = jdbc.queryForList("SELECT topic, type, version, payload::text AS payload FROM pms.outbox_event");
        assertThat(rows).isNotEmpty();
        for (var r : rows) {
            Schema s = schema((String) r.get("topic"), (String) r.get("type"), (Integer) r.get("version"));
            List<Error> errors = s.validate(JSON.readTree((String) r.get("payload")));
            assertThat(errors).as(r.get("type") + " " + r.get("payload")).isEmpty();
        }
    }

    /** 2.3-M3: a room cleaned, inspected, failed and overridden writes RoomStatusChanged, RoomReady and CleaningRequired. */
    @Test
    void statusEventsMatchTheirSchemas() throws Exception {
        everyWrittenEventMatchesItsSchema();
        String id = jdbc.queryForObject("SELECT id::text FROM rooms.room WHERE number = '101'", String.class);
        String[][] steps = {{"CLEANING", null}, {"CLEAN", null}, {"DIRTY", "missed the bathroom"}, {"INSPECTED", "GM checked it"}};
        int version = 0;
        for (String[] step : steps) {
            String body = "{\"dimension\":\"HOUSEKEEPING\",\"to\":\"" + step[0] + "\",\"expectedVersion\":" + version++
                    + (step[1] == null ? "" : ",\"note\":\"" + step[1] + "\"") + "}";
            mvc.perform(post("/api/v1/rooms/" + id + "/status").header("Authorization", "Bearer " + RoomStatusApiTest.ALL)
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        }
        var rows = jdbc.queryForList("SELECT topic, type, version, payload::text AS payload FROM pms.outbox_event");
        assertThat(rows).extracting(r -> r.get("type")).contains("RoomStatusChanged", "RoomReady", "CleaningRequired");
        for (var r : rows) {
            List<Error> errors = schema((String) r.get("topic"), (String) r.get("type"), (Integer) r.get("version"))
                    .validate(JSON.readTree((String) r.get("payload")));
            assertThat(errors).as(r.get("type") + " " + r.get("payload")).isEmpty();
        }
        for (String type : List.of("RoomStatusChanged", "RoomReady", "CleaningRequired")) {
            assertThat(schema("rooms.events", type, 1).validate(JSON.readTree("{\"roomId\":\"" + UUID.randomUUID() + "\"}")))
                    .as(type + " without its fields").isNotEmpty();
        }
    }

    @Test
    void blockEventsMatchTheirSchemas() throws Exception {   // 2.3-M4 plan §3.5, §4 test 7
        everyWrittenEventMatchesItsSchema();
        String id = jdbc.queryForObject("SELECT id::text FROM rooms.room WHERE number = '101'", String.class);
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        String body = "{\"roomId\":\"" + id + "\",\"kind\":\"OOO\",\"from\":\"" + today + "\",\"to\":\"" + today.plusDays(1)
                + "\",\"reasonCode\":\"MAINTENANCE\"}";
        String json = mvc.perform(post("/api/v1/room-blocks").header("Authorization", "Bearer " + RoomBlocksApiTest.MANAGER)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String blockId = JSON.readTree(json).get("id").asString();
        mvc.perform(post("/api/v1/room-blocks/" + blockId + "/release").header("Authorization", "Bearer " + RoomBlocksApiTest.MANAGER)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"done\",\"version\":1}")).andExpect(status().isOk());
        var rows = jdbc.queryForList("SELECT topic, type, version, payload::text AS payload FROM pms.outbox_event");
        assertThat(rows).extracting(r -> r.get("type")).contains("RoomBlocked", "RoomUnblocked", "RoomStatusChanged", "CleaningRequired");
        for (var r : rows) {
            List<Error> errors = schema((String) r.get("topic"), (String) r.get("type"), (Integer) r.get("version"))
                    .validate(JSON.readTree((String) r.get("payload")));
            assertThat(errors).as(r.get("type") + " " + r.get("payload")).isEmpty();
        }
        for (String type : List.of("RoomBlocked", "RoomUnblocked")) {
            assertThat(schema("rooms.events", type, 1).validate(JSON.readTree("{\"roomId\":\"" + UUID.randomUUID() + "\"}")))
                    .as(type + " without its fields").isNotEmpty();
        }
    }

    @Test
    void aPayloadMissingAFieldFailsTheSchema() throws Exception {
        JsonNode bad = JSON.readTree("{\"roomTypeId\":\"" + UUID.randomUUID() + "\",\"roomTypeCode\":\"SUITE\"}");
        assertThat(schema("rooms.events", "RoomTypeCapacityChanged", 1).validate(bad)).isNotEmpty();
    }
}
