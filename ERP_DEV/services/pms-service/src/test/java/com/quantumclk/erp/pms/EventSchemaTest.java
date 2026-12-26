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

    @Test
    void aPayloadMissingAFieldFailsTheSchema() throws Exception {
        JsonNode bad = JSON.readTree("{\"roomTypeId\":\"" + UUID.randomUUID() + "\",\"roomTypeCode\":\"SUITE\"}");
        assertThat(schema("rooms.events", "RoomTypeCapacityChanged", 1).validate(bad)).isNotEmpty();
    }
}
