package com.quantumclk.erp.pms.rooms.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.quantumclk.erp.pms.TestSupport;
import com.quantumclk.erp.pms.rooms.RoomBlock;
import com.quantumclk.erp.pms.rooms.RoomBlockListener;
import com.quantumclk.erp.pms.shared.ApiException;

import tools.jackson.databind.json.JsonMapper;

/**
 * The stock hook (2.3-M4 plan §3.6, §4 test 6; D-473): listeners run inside the block's transaction and may refuse,
 * which undoes the whole block. 2.1-A4 adds the real stock listener.
 */
@SpringBootTest(properties = "erp.pms.block-job.enabled=false")
@AutoConfigureMockMvc
@Import({TestSupport.class, BlockListenerTest.Listener.class})
class BlockListenerTest {

    static final String MANAGER = TestSupport.staff("MANAGER", "rooms.read", "rooms.block");
    static final String ADMIN = TestSupport.staff("ADMIN", "rooms.read", "rooms.configure");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    static final List<String> CALLS = new CopyOnWriteArrayList<>();

    /** Refuses OOO blocks that start on a "sold out" day (today + 9); records what it saw, including the block's own row. */
    @TestConfiguration(proxyBeanMethods = false)
    static class Listener {
        @Bean
        RoomBlockListener soldOut(JdbcTemplate jdbc) {
            return new RoomBlockListener() {
                @Override
                public void onBlocked(RoomBlock b) {
                    Integer rows = jdbc.queryForObject("SELECT count(*) FROM rooms.room_block WHERE id = ?", Integer.class, b.id());
                    CALLS.add("blocked " + b.kind() + " " + b.from() + ".." + b.to() + " rows=" + rows);
                    if (b.kind().equals("OOO") && b.from().equals(TODAY.plusDays(9)))
                        throw new ApiException(HttpStatus.CONFLICT, "SOLD_OUT", "Sold out on " + b.from(), Map.of(b.from().toString(), "SOLD_OUT"));
                }

                @Override
                public void onExtended(RoomBlock b, LocalDate oldTo) {
                    CALLS.add("extended " + oldTo + ".." + b.to());
                }

                @Override
                public void onUnblocked(RoomBlock b) {
                    CALLS.add("unblocked " + b.state() + " freedFrom=" + b.freedFrom());
                }
            };
        }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void setUp() throws Exception {
        CALLS.clear();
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
                        "maxAdults", 2, "maxChildren", 1, "maxOccupancy", 3, "extraBedAllowed", false, "plannedRooms", 1)),
                "zones", List.of(Map.of("ref", "z1", "name", "Cottage zone")),
                "features", List.of(),
                "rooms", List.of(Map.of("number", "C1", "typeRef", "t1", "zoneRef", "z1", "featureRefs", List.of())));
        mvc.perform(post("/api/v1/rooms/setup").header("Authorization", "Bearer " + ADMIN)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(setup)))
                .andExpect(status().isCreated());
        jdbc.update("DELETE FROM pms.outbox_event");
    }

    String create(String kind, LocalDate from, LocalDate to, int expectedStatus) throws Exception {
        String roomId = jdbc.queryForObject("SELECT id::text FROM rooms.room WHERE number = 'C1'", String.class);
        String body = JSON.writeValueAsString(Map.of("roomId", roomId, "kind", kind, "from", from.toString(), "to", to.toString(),
                "reasonCode", "MAINTENANCE"));
        return mvc.perform(post("/api/v1/room-blocks").header("Authorization", "Bearer " + MANAGER)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is(expectedStatus)).andReturn().getResponse().getContentAsString();
    }

    @Test
    void aRefusalUndoesTheWholeBlock() throws Exception {
        create("OOO", TODAY.plusDays(9), TODAY.plusDays(10), 409);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms.room_block", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pms.outbox_event", Integer.class)).isZero();
        assertThat(CALLS).singleElement().satisfies(c -> assertThat(c).endsWith("rows=1"));   // it saw the row, then it was rolled back
    }

    @Test
    void listenersHearCreateExtendAndRelease() throws Exception {
        String id = JSON.readTree(create("OOS", TODAY, TODAY.plusDays(1), 201)).get("id").asString();
        mvc.perform(post("/api/v1/room-blocks/" + id + "/extend").header("Authorization", "Bearer " + MANAGER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("to", TODAY.plusDays(3).toString(), "version", 1))))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/room-blocks/" + id + "/release").header("Authorization", "Bearer " + MANAGER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("reason", "done", "version", 2))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("RELEASED"));
        assertThat(CALLS).containsExactly(
                "blocked OOS " + TODAY + ".." + TODAY.plusDays(1) + " rows=1",
                "extended " + TODAY.plusDays(1) + ".." + TODAY.plusDays(3),
                "unblocked RELEASED freedFrom=" + TODAY);
    }
}
