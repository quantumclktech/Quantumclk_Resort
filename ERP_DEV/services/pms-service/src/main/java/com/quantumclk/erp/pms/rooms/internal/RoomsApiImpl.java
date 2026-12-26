package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.RoomState;
import com.quantumclk.erp.pms.rooms.RoomsApi;
import com.quantumclk.erp.pms.shared.Actor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
class RoomsApiImpl implements RoomsApi {
    private final JdbcTemplate jdbc;
    private final StatusService status;

    RoomsApiImpl(JdbcTemplate jdbc, StatusService status) {
        this.jdbc = jdbc;
        this.status = status;
    }

    @Override
    public int activeRooms(UUID roomTypeId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM rooms.room WHERE room_type_id = ? AND status = 'ACTIVE'", Integer.class, roomTypeId);
        return n == null ? 0 : n;
    }

    @Override
    public RoomState checkIn(UUID roomId, String stayRef, Actor actor, String gmOverrideReason) {
        return status.checkIn(roomId, stayRef, actor, gmOverrideReason);
    }

    @Override
    public RoomState checkOut(UUID roomId, String stayRef, Actor actor) {
        return status.checkOut(roomId, stayRef, actor);
    }
}
