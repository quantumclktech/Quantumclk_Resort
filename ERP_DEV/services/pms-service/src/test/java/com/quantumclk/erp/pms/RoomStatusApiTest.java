package com.quantumclk.erp.pms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

import tools.jackson.databind.json.JsonMapper;

/**
 * Room status through the API (2.3-M3 plan §3.1–§3.5, §4 tests 3–5; D-467…D-470): the housekeeping flow, inspection on
 * and off, reasons, the override, stale taps, history and events.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSupport.class)
class RoomStatusApiTest {

    static final String ALL = TestSupport.staff("ADMIN", "rooms.read", "rooms.configure", "housekeeping.tasks_complete",
            "housekeeping.inspect", "rooms.status_update", "rooms.status_override");
    static final String HOUSEKEEPER = TestSupport.staff("MANAGER", "rooms.read", "housekeeping.tasks_complete");
    static final String SUPERVISOR = TestSupport.staff("MANAGER", "rooms.read", "housekeeping.inspect");
    static final String VIEWER = TestSupport.staff("MANAGER", "rooms.read");
    static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void setUp() throws Exception {
        for (String t : List.of("rooms.room_block", "rooms.room_status_history", "rooms.room_feature_link", "rooms.room", "rooms.room_feature",
                "rooms.room_zone", "rooms.room_type", "rooms.room_category", "pms.outbox_event", "pms.idempotency_key")) {
            if (t.equals("rooms.room_status_history")) jdbc.execute("ALTER TABLE rooms.room_status_history DISABLE TRIGGER USER");
            jdbc.update("DELETE FROM " + t);
            if (t.equals("rooms.room_status_history")) jdbc.execute("ALTER TABLE rooms.room_status_history ENABLE TRIGGER USER");
        }
        jdbc.update("UPDATE rooms.room_setting SET inspection_required = true");
        mvc.perform(post("/api/v1/rooms/setup").header("Authorization", "Bearer " + RoomSetupTest.ADMIN)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(RoomSetupTest.setup(RoomSetupTest.twoTypesFiveRooms()))))
                .andExpect(status().isCreated());
        jdbc.update("DELETE FROM pms.outbox_event");
    }

    String id(String number) {
        return jdbc.queryForObject("SELECT id::text FROM rooms.room WHERE number = ?", String.class, number);
    }

    ResultActions change(String token, String number, String to, int version, String reason) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("dimension", "HOUSEKEEPING", "to", to, "expectedVersion", version));
        if (reason != null) body.put("note", reason);
        return mvc.perform(post("/api/v1/rooms/" + id(number) + "/status").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body)));
    }

    List<String> events(String type) {
        return jdbc.queryForList("SELECT payload::text FROM pms.outbox_event WHERE type = ? ORDER BY seq", String.class, type);
    }

    @Test
    void newRoomsStartVacantDirtyAndListWhatTheCallerMayDo() throws Exception {
        mvc.perform(get("/api/v1/rooms").header("Authorization", "Bearer " + HOUSEKEEPER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].occupancy").value("VACANT"))
                .andExpect(jsonPath("$[0].housekeeping").value("DIRTY"))
                .andExpect(jsonPath("$[0].service").value("IN_SERVICE"))
                .andExpect(jsonPath("$[0].roomStatus").value("VD"))
                .andExpect(jsonPath("$[0].statusVersion").value(0))
                .andExpect(jsonPath("$[0].allowedChanges", hasSize(1)))
                .andExpect(jsonPath("$[0].allowedChanges[0].to").value("CLEANING"))
                .andExpect(jsonPath("$[0].allowedChanges[0].reasonRequired").value(false));
        mvc.perform(get("/api/v1/rooms").header("Authorization", "Bearer " + VIEWER))
                .andExpect(jsonPath("$[0].allowedChanges", hasSize(0)));
        mvc.perform(get("/api/v1/rooms/status-summary").header("Authorization", "Bearer " + VIEWER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.counts.VD").value(5));
    }

    @Test
    void cleanThenInspectMakesTheRoomReadyWithHistoryAndEvents() throws Exception {
        change(HOUSEKEEPER, "101", "CLEANING", 0, null).andExpect(status().isOk()).andExpect(jsonPath("$.roomStatus").value("VD"));
        change(HOUSEKEEPER, "101", "CLEAN", 1, null).andExpect(status().isOk()).andExpect(jsonPath("$.roomStatus").value("VC"));
        assertThat(events("RoomReady")).isEmpty();
        change(SUPERVISOR, "101", "INSPECTED", 2, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.roomStatus").value("READY"))
                .andExpect(jsonPath("$.statusVersion").value(3));
        assertThat(events("RoomStatusChanged")).hasSize(3);
        assertThat(events("RoomReady")).singleElement().satisfies(p -> assertThat(p).contains(id("101")));

        mvc.perform(get("/api/v1/rooms/" + id("101") + "/status-history").header("Authorization", "Bearer " + VIEWER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].from").value("CLEAN"))
                .andExpect(jsonPath("$[0].to").value("INSPECTED"))
                .andExpect(jsonPath("$[0].derivedAfter").value("READY"));
    }

    @Test
    void withInspectionOffCleanIsReady() throws Exception {
        jdbc.update("UPDATE rooms.room_setting SET inspection_required = false");
        change(HOUSEKEEPER, "101", "CLEANING", 0, null).andExpect(status().isOk());
        change(HOUSEKEEPER, "101", "CLEAN", 1, null).andExpect(status().isOk()).andExpect(jsonPath("$.roomStatus").value("READY"));
        assertThat(events("RoomReady")).hasSize(1);
    }

    @Test
    void failingAnInspectionNeedsAReasonAndAsksForCleaning() throws Exception {
        jdbc.update("UPDATE rooms.room SET housekeeping = 'CLEAN' WHERE number = '101'");
        change(SUPERVISOR, "101", "DIRTY", 0, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.note").value("REQUIRED"));
        change(SUPERVISOR, "101", "DIRTY", 0, "bathroom not done").andExpect(status().isOk());
        assertThat(events("CleaningRequired")).singleElement().satisfies(p -> assertThat(p).contains("FAILED_INSPECTION"));
    }

    @Test
    void aChangeNotInTheTableIsRefusedWithWhatIsAllowed() throws Exception {
        change(HOUSEKEEPER, "101", "INSPECTED", 0, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"))
                .andExpect(jsonPath("$.fields.CLEANING").value("ALLOWED"));
        change(VIEWER, "101", "CLEANING", 0, null).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/rooms/" + id("101") + "/status").header("Authorization", "Bearer " + ALL)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"dimension\":\"OCCUPANCY\",\"to\":\"OCCUPIED\",\"expectedVersion\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.dimension").exists());
    }

    @Test
    void theOverrideNeedsAReasonAndIsAudited() throws Exception {
        change(ALL, "101", "INSPECTED", 0, null).andExpect(status().isBadRequest());
        change(ALL, "101", "INSPECTED", 0, "checked by the GM").andExpect(status().isOk()).andExpect(jsonPath("$.roomStatus").value("READY"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pms.audit_event WHERE action = 'ROOM_STATUS_OVERRIDDEN' AND reason = 'checked by the GM'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT override FROM rooms.room_status_history", Boolean.class)).isTrue();
    }

    @Test
    void aStaleTapIsRefusedAndMasterEditsDontCollide() throws Exception {
        change(HOUSEKEEPER, "101", "CLEANING", 0, null).andExpect(status().isOk());
        change(HOUSEKEEPER, "101", "CLEANING", 0, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STALE"));

        Map<String, Object> r = jdbc.queryForMap("SELECT version, room_type_id::text AS t, zone_id::text AS z FROM rooms.room WHERE number = '101'");
        Map<String, Object> edit = new HashMap<>(Map.of("number", "101", "roomTypeId", r.get("t"), "zoneId", r.get("z"), "featureIds", List.of(),
                "accessible", false, "notes", "near the lift", "version", r.get("version")));
        mvc.perform(put("/api/v1/rooms/" + id("101")).header("Authorization", "Bearer " + RoomSetupTest.ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(edit)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.housekeeping").value("CLEANING"));
        change(HOUSEKEEPER, "101", "CLEAN", 1, null).andExpect(status().isOk());
    }

    @Test
    void historyCantBeChangedAndArchivedRoomsDontChange() throws Exception {
        change(HOUSEKEEPER, "101", "CLEANING", 0, null).andExpect(status().isOk());
        assertThatThrownBy(() -> jdbc.update("UPDATE rooms.room_status_history SET note = 'x'")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM rooms.room_status_history")).hasMessageContaining("append-only");

        mvc.perform(post("/api/v1/rooms/" + id("102") + "/archive").header("Authorization", "Bearer " + ALL)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"closed\"}")).andExpect(status().isOk());
        change(HOUSEKEEPER, "102", "CLEANING", 0, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ARCHIVED"));
    }
}
