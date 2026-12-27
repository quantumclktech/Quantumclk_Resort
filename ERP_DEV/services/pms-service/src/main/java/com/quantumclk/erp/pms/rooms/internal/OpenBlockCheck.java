package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.RoomUsageCheck;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** A room with a planned or running block can't be archived (2.3-M4 plan §3.2, D-472): cancel or release the block first. */
@Component
class OpenBlockCheck implements RoomUsageCheck {
    private final JdbcTemplate jdbc;

    OpenBlockCheck(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<String> reasonNotToArchive(UUID roomId) {
        return jdbc.queryForList("""
                        SELECT kind || ' ' || to_char(from_date, 'DD Mon') || '–' || to_char(to_date, 'DD Mon') FROM rooms.room_block
                        WHERE room_id = ? AND state IN ('SCHEDULED', 'ACTIVE') ORDER BY from_date LIMIT 1""", String.class, roomId)
                .stream().findFirst()
                .map(b -> "This room has a block (" + b + "). Cancel or release the block first.");
    }
}
