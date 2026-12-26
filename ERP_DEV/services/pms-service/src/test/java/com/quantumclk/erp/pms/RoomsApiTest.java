package com.quantumclk.erp.pms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.quantumclk.erp.pms.rooms.RoomState;
import com.quantumclk.erp.pms.rooms.RoomStatus;
import com.quantumclk.erp.pms.rooms.RoomsApi;
import com.quantumclk.erp.pms.shared.ApiException;
import com.quantumclk.erp.pms.shared.Actor;

import tools.jackson.databind.json.JsonMapper;

/**
 * What front office (2.4) gets (2.3-M3 plan §3.3–§3.4, §4 test 6; D-232, D-467): check-in needs a READY room unless
 * the GM override is passed (audited, Q-064); check-out leaves the room dirty; both are idempotent by stay reference.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSupport.class)
class RoomsApiTest {

    static final Actor DESK = new Actor("auth0|desk", "Front desk (test)");

    @Autowired RoomsApi rooms;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired PlatformTransactionManager txManager;

    UUID room;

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
                        .content(JsonMapper.builder().build().writeValueAsString(RoomSetupTest.setup(RoomSetupTest.twoTypesFiveRooms()))))
                .andExpect(status().isCreated());
        room = jdbc.queryForObject("SELECT id FROM rooms.room WHERE number = '101'", UUID.class);
        jdbc.update("DELETE FROM pms.outbox_event");
    }

    <T> T inTx(java.util.function.Supplier<T> work) {
        return new TransactionTemplate(txManager).execute(s -> work.get());
    }

    int history() {
        return jdbc.queryForObject("SELECT count(*) FROM rooms.room_status_history", Integer.class);
    }

    @Test
    void checkInNeedsAReadyRoomUnlessTheGmOverrides() {
        assertThatThrownBy(() -> inTx(() -> rooms.checkIn(room, "STAY-1", DESK, null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code).isEqualTo("NOT_READY"));
        RoomState s = inTx(() -> rooms.checkIn(room, "STAY-1", DESK, "GM approved: guest arrived early"));
        assertThat(s.status()).isEqualTo(RoomStatus.OD);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pms.audit_event WHERE action = 'ROOM_CHECKIN_OVERRIDE'", Integer.class)).isEqualTo(1);
    }

    @Test
    void checkInAndOutAreIdempotentByStay() {
        jdbc.update("UPDATE rooms.room SET housekeeping = 'INSPECTED' WHERE id = ?", room);
        assertThat(inTx(() -> rooms.checkIn(room, "STAY-1", DESK, null)).status()).isEqualTo(RoomStatus.OC);
        int after = history();
        assertThat(inTx(() -> rooms.checkIn(room, "STAY-1", DESK, null)).status()).isEqualTo(RoomStatus.OC);
        assertThat(history()).isEqualTo(after);
        assertThatThrownBy(() -> inTx(() -> rooms.checkIn(room, "STAY-2", DESK, null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code).isEqualTo("ROOM_OCCUPIED"));

        assertThatThrownBy(() -> inTx(() -> rooms.checkOut(room, "STAY-9", DESK)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code).isEqualTo("STAY_MISMATCH"));
        RoomState out = inTx(() -> rooms.checkOut(room, "STAY-1", DESK));
        assertThat(out.status()).isEqualTo(RoomStatus.VD);
        assertThat(out.housekeeping()).isEqualTo(RoomStatus.Housekeeping.DIRTY);
        int afterOut = history();
        assertThat(inTx(() -> rooms.checkOut(room, "STAY-1", DESK)).status()).isEqualTo(RoomStatus.VD);
        assertThat(history()).isEqualTo(afterOut);
        assertThat(jdbc.queryForList("SELECT payload::text FROM pms.outbox_event WHERE type = 'CleaningRequired'", String.class))
                .singleElement().satisfies(p -> assertThat(p).contains("CHECKOUT"));
    }

    @Test
    void anOccupiedRoomCantBeArchived() throws Exception {
        jdbc.update("UPDATE rooms.room SET housekeeping = 'INSPECTED' WHERE id = ?", room);
        inTx(() -> rooms.checkIn(room, "STAY-1", DESK, null));
        mvc.perform(post("/api/v1/rooms/" + room + "/archive").header("Authorization", "Bearer " + RoomSetupTest.ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"closing\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IN_USE"));
    }
}
