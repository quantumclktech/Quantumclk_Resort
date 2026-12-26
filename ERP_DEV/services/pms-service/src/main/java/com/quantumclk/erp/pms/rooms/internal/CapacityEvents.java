package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.events.NewEvent;
import com.quantumclk.erp.events.OutboxWriter;
import com.quantumclk.erp.pms.shared.CorrelationIdFilter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

/**
 * RoomTypeCapacityChanged v1 on rooms.events (ADR-008 §5, plan §3.4): the number of active rooms of a type, written
 * to the outbox in the same transaction as the change, one event per type per transaction. 2.1-A4 inventory turns
 * it into sellable stock. Schema: resources/events/rooms.events/RoomTypeCapacityChanged.v1.json.
 */
@Component
class CapacityEvents {
    static final String TOPIC = "rooms.events";
    static final String TYPE = "RoomTypeCapacityChanged";

    private final JdbcTemplate jdbc;
    private final OutboxWriter outbox;
    private final Clock clock;

    CapacityEvents(JdbcTemplate jdbc, OutboxWriter outbox, Clock clock) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.clock = clock;
    }

    void changed(Collection<UUID> roomTypeIds) {
        for (UUID typeId : new TreeSet<>(roomTypeIds)) {
            Map<String, Object> row = jdbc.queryForMap("""
                    SELECT t.code, (SELECT count(*) FROM rooms.room r WHERE r.room_type_id = t.id AND r.status = 'ACTIVE') AS active
                    FROM rooms.room_type t WHERE t.id = ?""", typeId);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("roomTypeId", typeId.toString());
            payload.put("roomTypeCode", row.get("code"));
            payload.put("activeRooms", ((Number) row.get("active")).intValue());
            payload.put("effectiveFrom", LocalDate.now(clock).toString());   // the resort's day (Asia/Kolkata)
            outbox.write(new NewEvent(TOPIC, "RoomType", typeId.toString(), TYPE, 1, payload, CorrelationIdFilter.current()));
        }
    }
}
