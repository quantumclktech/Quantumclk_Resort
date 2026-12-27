package com.quantumclk.erp.pms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import org.springframework.test.web.servlet.ResultActions;

import com.quantumclk.erp.pms.rooms.RoomsApi;
import com.quantumclk.erp.pms.shared.Actor;
import com.quantumclk.erp.pms.shared.ApiException;

import tools.jackson.databind.json.JsonMapper;

/** Room blocks through the API (2.3-M4 plan §3.2, §3.4, §4 tests 2, 4, 5; D-472, D-476). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSupport.class)
class RoomBlocksApiTest {

    static final String MANAGER = TestSupport.staff("MANAGER", "rooms.read", "rooms.block");
    static final String VIEWER = TestSupport.staff("MANAGER", "rooms.read");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired RoomsApi roomsApi;

    @BeforeEach
    void setUp() throws Exception {
        for (String t : List.of("rooms.room_block", "rooms.room_status_history", "rooms.room_feature_link", "rooms.room",
                "rooms.room_feature", "rooms.room_zone", "rooms.room_type", "rooms.room_category", "pms.outbox_event",
                "pms.idempotency_key")) {
            if (t.equals("rooms.room_status_history")) jdbc.execute("ALTER TABLE rooms.room_status_history DISABLE TRIGGER USER");
            jdbc.update("DELETE FROM " + t);
            if (t.equals("rooms.room_status_history")) jdbc.execute("ALTER TABLE rooms.room_status_history ENABLE TRIGGER USER");
        }
        mvc.perform(post("/api/v1/rooms/setup").header("Authorization", "Bearer " + RoomSetupTest.ADMIN)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(RoomSetupTest.setup(RoomSetupTest.twoTypesFiveRooms()))))
                .andExpect(status().isCreated());
        jdbc.update("DELETE FROM pms.outbox_event");
    }

    String id(String number) {
        return jdbc.queryForObject("SELECT id::text FROM rooms.room WHERE number = ?", String.class, number);
    }

    ResultActions block(String token, String number, String kind, LocalDate from, LocalDate to, String reason, String note) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("roomId", id(number));
        body.put("kind", kind);
        body.put("from", from == null ? null : from.toString());
        body.put("to", to == null ? null : to.toString());
        body.put("reasonCode", reason);
        if (note != null) body.put("note", note);
        return mvc.perform(post("/api/v1/room-blocks").header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body)));
    }

    String blockId(ResultActions r) throws Exception {
        return JSON.readTree(r.andReturn().getResponse().getContentAsString()).get("id").asString();
    }

    ResultActions action(String blockId, String what, Map<String, Object> body) throws Exception {
        return mvc.perform(post("/api/v1/room-blocks/" + blockId + "/" + what).header("Authorization", "Bearer " + MANAGER)
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body)));
    }

    Map<String, Object> room(String number) {
        return jdbc.queryForMap("SELECT occupancy, housekeeping, service, status_version FROM rooms.room WHERE number = ?", number);
    }

    List<String> events(String type) {
        return jdbc.queryForList("SELECT payload::text FROM pms.outbox_event WHERE type = ? ORDER BY seq", String.class, type);
    }

    @Test
    void aBlockFromTodayTakesTheRoomOutAtOnceWithHistoryAndEvents() throws Exception {
        String b = blockId(block(MANAGER, "101", "OOO", TODAY, TODAY.plusDays(2), "MAINTENANCE", "AC compressor")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("ACTIVE"))
                .andExpect(jsonPath("$.number").value("101"))
                .andExpect(jsonPath("$.kind").value("OOO"))
                .andExpect(jsonPath("$.from").value(TODAY.toString()))
                .andExpect(jsonPath("$.to").value(TODAY.plusDays(2).toString()))
                .andExpect(jsonPath("$.version").value(1)));
        assertThat(room("101")).containsEntry("service", "OUT_OF_ORDER");
        assertThat(jdbc.queryForList("SELECT to_value FROM rooms.room_status_history WHERE room_id = ?::uuid AND dimension = 'SERVICE'",
                String.class, id("101"))).containsExactly("OUT_OF_ORDER");
        assertThat(events("RoomBlocked")).singleElement().satisfies(p -> assertThat(p).contains(b, "OOO").doesNotContain("compressor"));
        assertThat(events("RoomStatusChanged")).singleElement().satisfies(p -> assertThat(p).contains("SERVICE", "OOO"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pms.audit_event WHERE action = 'ROOM_BLOCK_CREATED' AND entity_id = ?::uuid",
                Integer.class, b)).isEqualTo(1);
        mvc.perform(get("/api/v1/rooms").header("Authorization", "Bearer " + VIEWER))
                .andExpect(jsonPath("$[0].number").value("101"))
                .andExpect(jsonPath("$[0].roomStatus").value("OOO"))
                .andExpect(jsonPath("$[0].blockedUntil").value(TODAY.plusDays(2).toString()))
                .andExpect(jsonPath("$[1].blockedUntil").doesNotExist());
    }

    @Test
    void aFutureBlockWaitsAndLeavesTheRoomAsItIs() throws Exception {
        block(MANAGER, "102", "OOS", TODAY.plusDays(3), TODAY.plusDays(4), "DEEP_CLEAN", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("SCHEDULED"));
        assertThat(room("102")).containsEntry("service", "IN_SERVICE").containsEntry("status_version", 0);
        assertThat(events("RoomBlocked")).hasSize(1);        // planned blocks are announced (channel stock needs the dates)
        assertThat(events("RoomStatusChanged")).isEmpty();
        mvc.perform(get("/api/v1/room-blocks").header("Authorization", "Bearer " + VIEWER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].number").value("102"))
                .andExpect(jsonPath("$[0].state").value("SCHEDULED"))
                .andExpect(jsonPath("$[0].createdBy").exists());
    }

    @Test
    void wrongInputAndClashesAreRefusedWithTheReason() throws Exception {
        block(MANAGER, "101", "OOO", TODAY.minusDays(1), TODAY, "MAINTENANCE", null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.from").value("PAST"));
        block(MANAGER, "101", "OOO", TODAY, null, "MAINTENANCE", null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.to").value("REQUIRED"));
        block(MANAGER, "101", "OOO", TODAY, TODAY, "OTHER", null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.note").value("REQUIRED"));
        block(MANAGER, "101", "OOO", TODAY.plusDays(2), TODAY.plusDays(4), "MAINTENANCE", null).andExpect(status().isCreated());
        block(MANAGER, "101", "OOS", TODAY.plusDays(4), TODAY.plusDays(6), "DEEP_CLEAN", null)   // touches the last day
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BLOCK_OVERLAP"))
                .andExpect(jsonPath("$.fields.from").value(TODAY.plusDays(2).toString()))
                .andExpect(jsonPath("$.fields.to").value(TODAY.plusDays(4).toString()));
        block(MANAGER, "101", "OOS", TODAY.plusDays(5), TODAY.plusDays(6), "DEEP_CLEAN", null).andExpect(status().isCreated());
        block(VIEWER, "102", "OOO", TODAY, TODAY, "MAINTENANCE", null).andExpect(status().isForbidden());
    }

    @Test
    void anOccupiedRoomCantBeBlockedFromTodayButCanLater() throws Exception {
        jdbc.update("UPDATE rooms.room SET housekeeping = 'INSPECTED' WHERE number = '103'");
        roomsApi.checkIn(UUID.fromString(id("103")), "STAY-9", new Actor("auth0|desk", "Front desk (test)"), null);
        block(MANAGER, "103", "OOO", TODAY, TODAY.plusDays(1), "MAINTENANCE", null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROOM_OCCUPIED"));
        block(MANAGER, "103", "OOO", TODAY.plusDays(5), TODAY.plusDays(6), "MAINTENANCE", null).andExpect(status().isCreated());
    }

    @Test
    void releasingEarlyBringsTheRoomBackDirtyAndTellsHousekeeping() throws Exception {
        String b = blockId(block(MANAGER, "101", "OOO", TODAY, TODAY.plusDays(5), "RENOVATION", null));
        action(b, "release", Map.of("version", 1)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.reason").value("REQUIRED"));
        action(b, "release", Map.of("reason", "fixed early", "version", 0))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STALE"));
        action(b, "release", Map.of("reason", "fixed early", "version", 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("RELEASED"))
                .andExpect(jsonPath("$.endReason").value("fixed early"));
        assertThat(room("101")).containsEntry("service", "IN_SERVICE").containsEntry("housekeeping", "DIRTY");
        assertThat(events("RoomUnblocked")).singleElement().satisfies(p -> assertThat(p).contains(b, "RELEASED"));
        assertThat(events("CleaningRequired")).singleElement().satisfies(p -> assertThat(p).contains("AFTER_BLOCK"));
        action(b, "release", Map.of("reason", "again", "version", 2))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_ACTIVE"));
    }

    @Test
    void aCleanRoomIsMarkedDirtyAfterAnOutOfServiceBlockToo() throws Exception {   // D-476: both kinds
        jdbc.update("UPDATE rooms.room SET housekeeping = 'INSPECTED' WHERE number = '102'");
        String b = blockId(block(MANAGER, "102", "OOS", TODAY, TODAY, "MAINTENANCE", "AC check"));
        assertThat(room("102")).containsEntry("service", "OUT_OF_SERVICE");
        action(b, "release", Map.of("reason", "AC fine", "version", 1)).andExpect(status().isOk());
        assertThat(room("102")).containsEntry("service", "IN_SERVICE").containsEntry("housekeeping", "DIRTY");
    }

    @Test
    void cancelIsForPlannedBlocksAndExtendOnlyMovesTheEndLater() throws Exception {
        String planned = blockId(block(MANAGER, "C1", "OOO", TODAY.plusDays(2), TODAY.plusDays(3), "OWNER_USE", null));
        String active = blockId(block(MANAGER, "C2", "OOO", TODAY, TODAY.plusDays(1), "MAINTENANCE", null));
        action(active, "cancel", Map.of("reason", "not needed", "version", 1))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_STARTED"));
        action(planned, "cancel", Map.of("reason", "owner not coming", "version", 1))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("CANCELLED"));
        assertThat(room("C1")).containsEntry("service", "IN_SERVICE").containsEntry("status_version", 0);
        assertThat(events("RoomUnblocked")).singleElement().satisfies(p -> assertThat(p).contains("CANCELLED"));

        action(active, "extend", Map.of("to", TODAY.plusDays(1).toString(), "version", 1))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.to").value("NOT_LATER"));
        block(MANAGER, "C2", "OOS", TODAY.plusDays(4), TODAY.plusDays(4), "DEEP_CLEAN", null).andExpect(status().isCreated());
        action(active, "extend", Map.of("to", TODAY.plusDays(4).toString(), "version", 1))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BLOCK_OVERLAP"));
        action(active, "extend", Map.of("to", TODAY.plusDays(3).toString(), "version", 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.to").value(TODAY.plusDays(3).toString()))
                .andExpect(jsonPath("$.version").value(2));
        assertThat(events("RoomBlocked")).hasSize(4);   // 3 creates + 1 extension
        assertThat(jdbc.queryForList("SELECT action FROM pms.audit_event WHERE entity_id IN (?::uuid, ?::uuid) ORDER BY occurred_at",
                String.class, planned, active))
                .contains("ROOM_BLOCK_CANCELLED", "ROOM_BLOCK_EXTENDED");
    }

    @Test
    void aBlockedRoomCantBeCheckedIntoOrArchived() throws Exception {
        jdbc.update("UPDATE rooms.room SET housekeeping = 'INSPECTED' WHERE number = '101'");
        block(MANAGER, "101", "OOS", TODAY, TODAY, "MAINTENANCE", null).andExpect(status().isCreated());
        try {
            roomsApi.checkIn(UUID.fromString(id("101")), "STAY-1", new Actor("auth0|desk", "Front desk (test)"), null);
            throw new AssertionError("check-in should be refused");
        } catch (ApiException e) {
            assertThat(e.code).isEqualTo("NOT_READY");
        }
        block(MANAGER, "102", "OOO", TODAY.plusDays(7), TODAY.plusDays(8), "MAINTENANCE", null).andExpect(status().isCreated());
        mvc.perform(post("/api/v1/rooms/" + id("102") + "/archive").header("Authorization", "Bearer " + RoomSetupTest.ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"closing\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IN_USE"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("block")));
    }

    @Test
    void theJobStatusIsVisible() throws Exception {
        mvc.perform(get("/api/v1/room-blocks/job").header("Authorization", "Bearer " + VIEWER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activated").isNumber())
                .andExpect(jsonPath("$.released").isNumber());
    }
}
