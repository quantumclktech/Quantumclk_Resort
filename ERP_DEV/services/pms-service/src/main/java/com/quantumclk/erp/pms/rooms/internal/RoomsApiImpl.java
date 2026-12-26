package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.RoomsApi;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
class RoomsApiImpl implements RoomsApi {
    private final JdbcTemplate jdbc;

    RoomsApiImpl(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public int activeRooms(UUID roomTypeId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM rooms.room WHERE room_type_id = ? AND status = 'ACTIVE'", Integer.class, roomTypeId);
        return n == null ? 0 : n;
    }
}
