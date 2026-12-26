package com.quantumclk.erp.pms.rooms.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.quantumclk.erp.pms.TestSupport;

import tools.jackson.databind.json.JsonMapper;

/** The block job with "today" moved by the test (2.3-M4 plan §3.3, §4 test 3; D-474, D-476). */
@SpringBootTest(properties = "erp.pms.block-job.enabled=false")
@AutoConfigureMockMvc
@Import(TestSupport.class)
class BlockJobTest {

    static final String MANAGER = TestSupport.staff("MANAGER", "rooms.read", "rooms.block");
    static final String ADMIN = TestSupport.staff("ADMIN", "rooms.read", "rooms.configure");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired BlockJob job;

    @BeforeEach
    void setUp() throws Exception {
        for (String t : List.of("rooms.room_block", "rooms.room_status_history", "rooms.room_feature_link", "rooms.room",
                "rooms.room_feature", "rooms.room_zone", "rooms.room_type", "rooms.room_category", "pms.outbox_event",
                "pms.idempotency_key")) {
            if (t.equals("rooms.room_status_history")) jdbc.execute("ALTER TABLE rooms.room_status_history DISABLE TRIGGER USER");
            jdbc.update("DELETE FROM " + t);
            if (t.equals("rooms.room_status_history")) jdbc.execute("ALTER TABLE rooms.room_status_history ENABLE TRIGGER USER");
        }
        Map<String, Object> setup = Map.of(
                "categories", List.of(Map.of("ref", "c1", "name", "Cottage")),
                "types", List.of(Map.of("ref", "t1", "name", "Wooden Cottage", "categoryRef", "c1", "baseOccupancy", 2,
                        "maxAdults", 2, "maxChildren", 1, "maxOccupancy", 3, "extraBedAllowed", false, "plannedRooms", 3)),
                "zones", List.of(Map.of("ref", "z1", "name", "Cottage zone")),
                "features", List.of(),
                "rooms", List.of(Map.of("number", "C1", "typeRef", "t1", "zoneRef", "z1", "featureRefs", List.of()),
                        Map.of("number", "C2", "typeRef", "t1", "zoneRef", "z1", "featureRefs", List.of()),
                        Map.of("number", "C3", "typeRef", "t1", "zoneRef", "z1", "featureRefs", List.of())));
        mvc.perform(post("/api/v1/rooms/setup").header("Authorization", "Bearer " + ADMIN)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(setup)))
                .andExpect(status().isCreated());
        jdbc.update("UPDATE rooms.room SET housekeeping = 'INSPECTED'");
        jdbc.update("DELETE FROM pms.outbox_event");
    }

    String block(String number, String kind, LocalDate from, LocalDate to) throws Exception {
        String roomId = jdbc.queryForObject("SELECT id::text FROM rooms.room WHERE number = ?", String.class, number);
        String body = JSON.writeValueAsString(Map.of("roomId", roomId, "kind", kind, "from", from.toString(), "to", to.toString(),
                "reasonCode", "MAINTENANCE"));
        String json = mvc.perform(post("/api/v1/room-blocks").header("Authorization", "Bearer " + MANAGER)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(json).get("id").asString();
    }

    Map<String, Object> room(String number) {
        return jdbc.queryForMap("SELECT service, housekeeping FROM rooms.room WHERE number = ?", number);
    }

    String state(String blockId) {
        return jdbc.queryForObject("SELECT state FROM rooms.room_block WHERE id = ?::uuid", String.class, blockId);
    }

    int events(String type) {
        return jdbc.queryForObject("SELECT count(*) FROM pms.outbox_event WHERE type = ?", Integer.class, type);
    }

    @Test
    void aBlockStartsOnItsFirstDayAndEndsAfterItsLastDay() throws Exception {
        String b = block("C1", "OOO", TODAY.plusDays(2), TODAY.plusDays(3));
        assertThat(job.run(TODAY.plusDays(1))).isEqualTo(new BlockJob.Result(0, 0));
        assertThat(room("C1")).containsEntry("service", "IN_SERVICE");

        assertThat(job.run(TODAY.plusDays(2))).isEqualTo(new BlockJob.Result(1, 0));
        assertThat(state(b)).isEqualTo("ACTIVE");
        assertThat(room("C1")).containsEntry("service", "OUT_OF_ORDER").containsEntry("housekeeping", "INSPECTED");

        assertThat(job.run(TODAY.plusDays(3))).isEqualTo(new BlockJob.Result(0, 0));   // the last day is still blocked
        assertThat(job.run(TODAY.plusDays(4))).isEqualTo(new BlockJob.Result(0, 1));
        assertThat(state(b)).isEqualTo("RELEASED");
        assertThat(room("C1")).containsEntry("service", "IN_SERVICE").containsEntry("housekeeping", "DIRTY");
        assertThat(events("RoomUnblocked")).isEqualTo(1);
        assertThat(events("CleaningRequired")).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT actor_label FROM rooms.room_status_history WHERE dimension = 'SERVICE' ORDER BY at",
                String.class)).allSatisfy(a -> assertThat(a).isEqualTo("system:block-job"));

        assertThat(job.run(TODAY.plusDays(4))).isEqualTo(new BlockJob.Result(0, 0));   // nothing twice
        assertThat(events("RoomUnblocked")).isEqualTo(1);
    }

    @Test
    void afterDowntimeOneRunCatchesUpOnEverythingDue() throws Exception {
        String started = block("C1", "OOS", TODAY.plusDays(1), TODAY.plusDays(1));   // whole block missed
        String running = block("C2", "OOO", TODAY.plusDays(1), TODAY.plusDays(9));
        assertThat(job.run(TODAY.plusDays(3))).isEqualTo(new BlockJob.Result(2, 1));
        assertThat(state(started)).isEqualTo("RELEASED");
        assertThat(state(running)).isEqualTo("ACTIVE");
        assertThat(room("C1")).containsEntry("service", "IN_SERVICE").containsEntry("housekeeping", "DIRTY");
        assertThat(room("C2")).containsEntry("service", "OUT_OF_ORDER");
    }

    @Test
    void twoRunsAtOnceDoEachBlockOnce() throws Exception {
        for (String n : List.of("C1", "C2", "C3")) block(n, "OOO", TODAY.plusDays(1), TODAY.plusDays(2));
        var a = CompletableFuture.supplyAsync(() -> job.run(TODAY.plusDays(1)));
        var b = CompletableFuture.supplyAsync(() -> job.run(TODAY.plusDays(1)));
        assertThat(a.get().activated() + b.get().activated()).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms.room_status_history WHERE dimension = 'SERVICE'", Integer.class))
                .isEqualTo(3);
    }

    @Test
    void theLastRunIsShown() throws Exception {
        block("C3", "OOS", TODAY.plusDays(1), TODAY.plusDays(1));
        job.run(TODAY.plusDays(1));
        mvc.perform(get("/api/v1/room-blocks/job").header("Authorization", "Bearer " + MANAGER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastRunAt").exists())
                .andExpect(jsonPath("$.activated").value(1))
                .andExpect(jsonPath("$.released").value(0))
                .andExpect(jsonPath("$.lastError").doesNotExist());
    }
}
