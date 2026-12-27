package com.quantumclk.erp.pms;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.quantumclk.erp.pms.rooms.RoomsDevSeed;

/**
 * The dev seed (2.3-M2 plan §3.8, D-464): off by default, so a new resort starts empty and sees the guided setup;
 * with PMS_DEV_SEED=true an empty pms_db gets the D-152 mix (36 rooms, made-up numbers); it never touches a resort
 * that already has rooms.
 */
@SpringBootTest
@Import(TestSupport.class)
class DevSeedTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired RoomsDevSeed seed;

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

    int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    @Test
    void offByDefault() {
        assertThat(seed.enabled()).isFalse();
        assertThat(count("SELECT count(*) FROM rooms.room")).isZero();
    }

    @Test
    void seedsTheGoldenHillsMixOnAnEmptyDatabase() {
        assertThat(seed.seedIfEmpty()).isTrue();
        assertThat(count("SELECT count(*) FROM rooms.room")).isEqualTo(36);
        assertThat(jdbc.queryForList("SELECT t.name || '=' || count(r.id) FROM rooms.room_type t JOIN rooms.room r ON r.room_type_id = t.id GROUP BY t.name ORDER BY t.name", String.class))
                .containsExactly("Premium Queen=14", "Premium Twin=5", "Private Pool Cottage=4", "Suite=1", "Wooden Cottage=12");
        assertThat(count("SELECT count(*) FROM rooms.room_category")).isEqualTo(4);
        assertThat(count("SELECT count(*) FROM pms.outbox_event WHERE type = 'RoomTypeCapacityChanged'")).isEqualTo(5);
        assertThat(jdbc.queryForList("SELECT DISTINCT actor_sub FROM pms.audit_event WHERE action = 'ROOM_SETUP_COMPLETED'", String.class))
                .contains("system:dev-seed");
    }

    @Test
    void leavesAResortWithRoomsAlone() {
        assertThat(seed.seedIfEmpty()).isTrue();
        assertThat(seed.seedIfEmpty()).isFalse();
        assertThat(count("SELECT count(*) FROM rooms.room")).isEqualTo(36);
    }
}
