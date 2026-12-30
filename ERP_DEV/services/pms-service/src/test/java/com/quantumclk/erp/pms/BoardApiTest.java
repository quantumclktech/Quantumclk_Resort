package com.quantumclk.erp.pms;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.notNullValue;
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

import tools.jackson.databind.json.JsonMapper;

/**
 * The room board, the drawer's block counts, the inspection queue and the housekeeper's phone list (2.3-M5 plan §3.1,
 * §3.3, §3.4, §4 tests 1, 4, 5; D-478…D-481).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSupport.class)
class BoardApiTest {

    static final String ALL = TestSupport.staff("ADMIN", "rooms.read", "rooms.configure", "housekeeping.tasks_complete",
            "housekeeping.inspect", "rooms.status_update", "rooms.status_override", "rooms.block");
    static final String VIEWER = TestSupport.staff("MANAGER", "rooms.read");
    static final String SUPERVISOR = TestSupport.staff("HOUSEKEEPING_SUPERVISOR", "rooms.read", "housekeeping.tasks_complete",
            "housekeeping.inspect");
    static final String HOUSEKEEPER = TestSupport.staff("HOUSEKEEPER", "housekeeping.tasks_read_own", "housekeeping.tasks_complete");
    static final String NOTHING = TestSupport.staff("SALES_EXECUTIVE", "leads.read_queue");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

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
    }

    String id(String number) {
        return jdbc.queryForObject("SELECT id::text FROM rooms.room WHERE number = ?", String.class, number);
    }

    int version(String number) {
        return jdbc.queryForObject("SELECT status_version FROM rooms.room WHERE number = ?", Integer.class, number);
    }

    ResultActions change(String token, String number, String to, String note) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("dimension", "HOUSEKEEPING", "to", to, "expectedVersion", version(number)));
        if (note != null) body.put("note", note);
        return mvc.perform(post("/api/v1/rooms/" + id(number) + "/status").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body)));
    }

    void clean(String number) throws Exception {
        change(ALL, number, "CLEANING", null).andExpect(status().isOk());
        change(ALL, number, "CLEAN", null).andExpect(status().isOk());
    }

    void block(String number, String state, LocalDate from, LocalDate to) {
        jdbc.update("""
                INSERT INTO rooms.room_block (id, room_id, kind, from_date, to_date, reason_code, state, created_by_sub, created_by_label, created_at)
                VALUES (?, ?::uuid, 'OOO', ?, ?, 'MAINTENANCE', ?, 'test', 'Test', now())""",
                UUID.randomUUID(), id(number), from, to, state);
    }

    ResultActions board(String token, String query) throws Exception {
        return mvc.perform(get("/api/v1/rooms/board" + query).header("Authorization", "Bearer " + token));
    }

    // ---------------------------------------------------------------- board (test 1)

    @Test
    void boardGivesCountsAndTilesInZoneFloorNumberOrder() throws Exception {
        clean("101");                                     // VC (inspection on)
        board(VIEWER, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.counts.VD").value(4))
                .andExpect(jsonPath("$.counts.VC").value(1))
                .andExpect(jsonPath("$.counts.READY").value(0))
                .andExpect(jsonPath("$.rooms", hasSize(5)))
                .andExpect(jsonPath("$.rooms[0].number").value("101"))   // zones in their set-up order, then floor, number
                .andExpect(jsonPath("$.rooms[3].number").value("C1"))
                .andExpect(jsonPath("$.rooms[0].roomStatus").value("VC"))
                .andExpect(jsonPath("$.rooms[0].zoneName").value("Main building"))
                .andExpect(jsonPath("$.rooms[0].since", notNullValue()))
                .andExpect(jsonPath("$.rooms[0].statusVersion").value(version("101")))
                .andExpect(jsonPath("$.rooms[0].allowedChanges", hasSize(0)));   // a viewer may change nothing
    }

    @Test
    void boardTilesCarryTheCallersAllowedChanges() throws Exception {
        clean("101");
        board(SUPERVISOR, "").andExpect(jsonPath("$.rooms[?(@.number == '101')].allowedChanges[*].to",
                org.hamcrest.Matchers.containsInAnyOrder("INSPECTED", "DIRTY")));
    }

    @Test
    void boardFiltersByZoneTypeFloorAndStatusButCountsStayForTheFilteredSet() throws Exception {
        clean("101");
        String zone = jdbc.queryForObject("SELECT id::text FROM rooms.room_zone WHERE name = 'Cottage zone'", String.class);
        board(VIEWER, "?zoneId=" + zone).andExpect(jsonPath("$.rooms", hasSize(2))).andExpect(jsonPath("$.total").value(2));
        board(VIEWER, "?roomStatus=VC").andExpect(jsonPath("$.rooms", hasSize(1))).andExpect(jsonPath("$.rooms[0].number").value("101"));
        board(VIEWER, "?floor=1").andExpect(jsonPath("$.rooms", hasSize(5)));
        String type = jdbc.queryForObject("SELECT id::text FROM rooms.room_type WHERE name = 'Wooden Cottage'", String.class);
        board(VIEWER, "?roomTypeId=" + type).andExpect(jsonPath("$.rooms", hasSize(2)));
        board(VIEWER, "?roomStatus=NOPE").andExpect(status().isBadRequest());
    }

    @Test
    void boardShowsBlockedUntilAndTheNextPlannedBlockAndLeavesArchivedRoomsOut() throws Exception {
        block("102", "SCHEDULED", TODAY.plusDays(3), TODAY.plusDays(5));
        mvc.perform(post("/api/v1/rooms/" + id("103") + "/archive").header("Authorization", "Bearer " + ALL)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"test\"}")).andExpect(status().isOk());
        board(VIEWER, "").andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.rooms[?(@.number == '103')]", hasSize(0)))
                .andExpect(jsonPath("$.rooms[?(@.number == '102')].nextBlock.from").value(TODAY.plusDays(3).toString()))
                .andExpect(jsonPath("$.rooms[?(@.number == '102')].nextBlock.to").value(TODAY.plusDays(5).toString()))
                .andExpect(jsonPath("$.rooms[?(@.number == '102')].nextBlock.kind").value("OOO"));
    }

    @Test
    void boardNeedsRoomsRead() throws Exception {
        board(HOUSEKEEPER, "").andExpect(status().isForbidden());
        board(NOTHING, "").andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/rooms/board")).andExpect(status().isUnauthorized());
    }

    void ended(String number, String state, LocalDate from, LocalDate to) {
        jdbc.update("""
                INSERT INTO rooms.room_block (id, room_id, kind, from_date, to_date, reason_code, state, created_by_sub, created_by_label,
                    created_at, ended_by_sub, ended_by_label, ended_at, ended_on, end_reason)
                VALUES (?, ?::uuid, 'OOS', ?, ?, 'DEEP_CLEAN', ?, 'test', 'Test', now(), 'test', 'Test', now(), ?, 'done')""",
                UUID.randomUUID(), id(number), from, to, state, to.plusDays(1));
    }

    @Test
    void blocksSummaryCountsTheLast30And90DaysAndWhatIsComing() throws Exception {
        ended("101", "RELEASED", TODAY.minusDays(12), TODAY.minusDays(10));    // last 30 and 90
        ended("101", "RELEASED", TODAY.minusDays(62), TODAY.minusDays(60));    // last 90 only
        ended("101", "RELEASED", TODAY.minusDays(122), TODAY.minusDays(120));  // neither
        ended("101", "CANCELLED", TODAY.minusDays(5), TODAY.minusDays(4));     // cancelled: never counted
        block("101", "SCHEDULED", TODAY.plusDays(7), TODAY.plusDays(8));      // upcoming
        block("102", "SCHEDULED", TODAY.plusDays(7), TODAY.plusDays(8));      // another room
        mvc.perform(get("/api/v1/rooms/" + id("101") + "/blocks-summary").header("Authorization", "Bearer " + VIEWER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.last30").value(1))
                .andExpect(jsonPath("$.last90").value(2))
                .andExpect(jsonPath("$.upcoming").value(1));
        mvc.perform(get("/api/v1/rooms/" + UUID.randomUUID() + "/blocks-summary").header("Authorization", "Bearer " + VIEWER))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- inspection queue (test 4)

    @Test
    void inspectionQueueListsVacantCleanRoomsOldestFirstWithWhoCleaned() throws Exception {
        clean("102");
        clean("101");
        jdbc.update("UPDATE rooms.room SET status_changed_at = now() - interval '40 minutes' WHERE number = '101'");
        mvc.perform(get("/api/v1/housekeeping/inspection-queue").header("Authorization", "Bearer " + SUPERVISOR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inspectionRequired").value(true))
                .andExpect(jsonPath("$.rooms", hasSize(2)))
                .andExpect(jsonPath("$.rooms[0].number").value("101"))
                .andExpect(jsonPath("$.rooms[0].cleanedBy").value("Test ADMIN"))
                .andExpect(jsonPath("$.rooms[0].statusVersion").value(version("101")))
                .andExpect(jsonPath("$.rooms[1].number").value("102"));
    }

    @Test
    void inspectionQueueLeavesOutBlockedAndOccupiedRoomsAndSaysWhenInspectionIsOff() throws Exception {
        clean("101");
        clean("102");
        jdbc.update("UPDATE rooms.room SET service = 'OUT_OF_ORDER' WHERE number = '102'");
        mvc.perform(get("/api/v1/housekeeping/inspection-queue").header("Authorization", "Bearer " + SUPERVISOR))
                .andExpect(jsonPath("$.rooms", hasSize(1)));
        jdbc.update("UPDATE rooms.room_setting SET inspection_required = false");
        mvc.perform(get("/api/v1/housekeeping/inspection-queue").header("Authorization", "Bearer " + SUPERVISOR))
                .andExpect(jsonPath("$.inspectionRequired").value(false))
                .andExpect(jsonPath("$.rooms", hasSize(0)));
    }

    @Test
    void inspectionQueueNeedsInspect() throws Exception {
        mvc.perform(get("/api/v1/housekeeping/inspection-queue").header("Authorization", "Bearer " + VIEWER))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/housekeeping/inspection-queue").header("Authorization", "Bearer " + HOUSEKEEPER))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- phone list (test 5)

    @Test
    void phoneListShowsRoomsToCleanCleaningFirstWithoutGuestData() throws Exception {
        clean("101");                                                   // CLEAN: not on the list
        change(ALL, "C2", "CLEANING", null).andExpect(status().isOk());  // CLEANING: first
        jdbc.update("UPDATE rooms.room SET service = 'OUT_OF_SERVICE' WHERE number = '103'");   // blocked: not on the list
        mvc.perform(get("/api/v1/housekeeping/rooms").header("Authorization", "Bearer " + HOUSEKEEPER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].number").value("C2"))
                .andExpect(jsonPath("$[0].housekeeping").value("CLEANING"))
                .andExpect(jsonPath("$[0].occupied").value(false))
                .andExpect(jsonPath("$[0].statusVersion").value(version("C2")))
                .andExpect(jsonPath("$[0]", not(hasKey("stayRef"))))
                .andExpect(jsonPath("$[0]", not(hasKey("notes"))))
                .andExpect(jsonPath("$[0]", not(hasKey("allowedChanges"))));
    }

    @Test
    void phoneListIsOpenToTasksReadOwnOrTasksCompleteOnly() throws Exception {
        mvc.perform(get("/api/v1/housekeeping/rooms").header("Authorization", "Bearer " + TestSupport.staff("HOUSEKEEPER",
                "housekeeping.tasks_read_own"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/housekeeping/rooms").header("Authorization", "Bearer " + TestSupport.staff("MANAGER",
                "housekeeping.tasks_complete"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/housekeeping/rooms").header("Authorization", "Bearer " + VIEWER)).andExpect(status().isForbidden());
    }

    @Test
    void aHousekeeperStartsAndFinishesButCannotInspectBlockConfigureOrOverride() throws Exception {
        change(HOUSEKEEPER, "101", "CLEANING", null).andExpect(status().isOk());
        change(HOUSEKEEPER, "101", "CLEAN", null).andExpect(status().isOk());
        change(HOUSEKEEPER, "101", "INSPECTED", null).andExpect(status().isConflict());   // INVALID_TRANSITION: not theirs
        change(HOUSEKEEPER, "102", "INSPECTED", "skip the line").andExpect(status().isConflict());
        mvc.perform(post("/api/v1/room-blocks").header("Authorization", "Bearer " + HOUSEKEEPER)
                .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/rooms/" + id("101") + "/archive").header("Authorization", "Bearer " + HOUSEKEEPER)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/rooms").header("Authorization", "Bearer " + HOUSEKEEPER)).andExpect(status().isForbidden());
    }
}
