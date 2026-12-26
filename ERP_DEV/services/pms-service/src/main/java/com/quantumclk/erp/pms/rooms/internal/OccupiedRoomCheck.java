package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.RoomUsageCheck;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** A room with a guest in it can't be archived (2.3-M3 plan §3): check the guest out first. */
@Component
class OccupiedRoomCheck implements RoomUsageCheck {
    private final JdbcTemplate jdbc;

    OccupiedRoomCheck(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<String> reasonNotToArchive(UUID roomId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM rooms.room WHERE id = ? AND occupancy = 'OCCUPIED'", Integer.class, roomId);
        return n != null && n > 0 ? Optional.of("A guest is staying in this room. Check them out before archiving it.") : Optional.empty();
    }
}
