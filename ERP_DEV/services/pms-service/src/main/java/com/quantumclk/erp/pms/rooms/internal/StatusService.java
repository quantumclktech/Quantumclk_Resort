package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.events.NewEvent;
import com.quantumclk.erp.events.OutboxWriter;
import com.quantumclk.erp.pms.rooms.RoomState;
import com.quantumclk.erp.pms.rooms.RoomStatus;
import com.quantumclk.erp.pms.rooms.RoomStatus.Dimension;
import com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping;
import com.quantumclk.erp.pms.rooms.RoomStatus.Occupancy;
import com.quantumclk.erp.pms.rooms.RoomStatus.Service;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.HistoryEntry;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.RoomView;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.StatusChange;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.StatusSummary;
import com.quantumclk.erp.pms.shared.Actor;
import com.quantumclk.erp.pms.shared.ApiException;
import com.quantumclk.erp.pms.shared.AuditLog;
import com.quantumclk.erp.pms.shared.CorrelationIdFilter;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The room status engine (2.3-M3 plan §3, D-467…D-470). Every change is one transaction: the room row (checked by
 * {@code status_version}), one history row, the audit row for overrides, and the events in the outbox.
 */
@org.springframework.stereotype.Service
class StatusService {
    private final JdbcTemplate jdbc;
    private final AuditLog audit;
    private final OutboxWriter outbox;
    private final RoomService rooms;
    private final Clock clock;
    private final ApplicationEventPublisher publisher;

    StatusService(JdbcTemplate jdbc, AuditLog audit, OutboxWriter outbox, RoomService rooms, Clock clock,
                  ApplicationEventPublisher publisher) {
        this.publisher = publisher;
        this.jdbc = jdbc;
        this.audit = audit;
        this.outbox = outbox;
        this.rooms = rooms;
        this.clock = clock;
    }

    /** The parts of a room the engine works on, read under a row lock. */
    private record Row(UUID id, String number, UUID roomTypeId, Occupancy occupancy, Housekeeping housekeeping, Service service,
                       boolean active, int statusVersion, String stayRef) {
        RoomStatus derived(boolean inspection) {
            return RoomStatus.derive(occupancy, housekeeping, service, inspection);
        }
    }

    // ---------------------------------------------------------------- a housekeeping change from the API

    @Transactional
    public RoomView change(Actor actor, UUID id, StatusChange c) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (c.dimension() == null) fields.put("dimension", "REQUIRED");
        else if (!"HOUSEKEEPING".equals(c.dimension())) fields.put("dimension", "NOT_HERE");   // occupancy: front office; service: blocks
        Housekeeping to = parse(c.to());
        if (to == null) fields.put("to", c.to() == null ? "REQUIRED" : "INVALID");
        if (c.expectedVersion() == null) fields.put("expectedVersion", "REQUIRED");
        if (c.note() != null && c.note().length() > 500) fields.put("note", "TOO_LONG");
        if (c.reasonCode() != null && c.reasonCode().length() > 30) fields.put("reasonCode", "TOO_LONG");
        if (!fields.isEmpty()) throw ApiException.invalid(fields);

        Row row = lock(id);
        if (!row.active) throw new ApiException(HttpStatus.CONFLICT, "ARCHIVED", "Restore the room before changing its status.");
        if (row.statusVersion != c.expectedVersion()) {
            String who = jdbc.queryForList("SELECT actor_label FROM rooms.room_status_history WHERE room_id = ? ORDER BY at DESC LIMIT 1",
                    String.class, id).stream().findFirst().orElse("someone");
            throw new ApiException(HttpStatus.CONFLICT, "STALE", "Room " + row.number + " was changed by " + who + ". Check again.");
        }
        boolean inspection = RoomService.inspectionRequired(jdbc);
        var held = Held.now();
        Optional<StatusRules.Change> rule = StatusRules.find(row.housekeeping, to, inspection, held);
        if (rule.isEmpty()) {
            Map<String, String> allowed = new LinkedHashMap<>();
            StatusRules.allowed(row.housekeeping, inspection, held).forEach(a -> allowed.put(a.to().name(), "ALLOWED"));
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_TRANSITION",
                    "Room " + row.number + " can't go from " + row.housekeeping + " to " + to + (allowed.isEmpty() ? "." : "; allowed: "
                            + String.join(", ", allowed.keySet()) + "."), allowed);
        }
        StatusRules.Change change = rule.get();
        String note = c.note() == null || c.note().isBlank() ? null : c.note().strip();
        if (change.reasonRequired() && note == null) throw ApiException.invalid(Map.of("note", "REQUIRED"));

        String reasonCode = c.reasonCode() != null ? c.reasonCode() : change.override() ? "OVERRIDE" : null;
        apply(row, Dimension.HOUSEKEEPING, row.housekeeping.name(), to.name(), "USER", change.override(), reasonCode, note,
                null, actor, inspection, change.cleaning());
        if (change.override()) {
            audit.record(actor, "ROOM_STATUS_OVERRIDDEN", "ROOM", id, Map.of("housekeeping", row.housekeeping.name()),
                    Map.of("housekeeping", to.name()), note);
        }
        return rooms.view(id);
    }

    // ---------------------------------------------------------------- front office (RoomsApi)

    @Transactional
    public RoomState checkIn(UUID id, String stayRef, Actor actor, String gmOverrideReason) {
        requireStay(stayRef);
        Row row = lock(id);
        if (!row.active) throw new ApiException(HttpStatus.CONFLICT, "ARCHIVED", "This room is archived.");
        if (row.occupancy == Occupancy.OCCUPIED) {
            if (stayRef.equals(row.stayRef)) return state(id);
            throw new ApiException(HttpStatus.CONFLICT, "ROOM_OCCUPIED", "Room " + row.number + " is occupied by another stay.");
        }
        boolean inspection = RoomService.inspectionRequired(jdbc);
        RoomStatus now = row.derived(inspection);
        boolean override = false;
        if (row.service != Service.IN_SERVICE)
            throw new ApiException(HttpStatus.CONFLICT, "NOT_READY", "Room " + row.number + " is out of service (" + now + ").");
        if (now != RoomStatus.READY) {
            if (gmOverrideReason == null || gmOverrideReason.isBlank())
                throw new ApiException(HttpStatus.CONFLICT, "NOT_READY", "Room " + row.number + " is not ready (" + now + ").");
            override = true;
        }
        String note = override ? gmOverrideReason.strip() : null;
        apply(row, Dimension.OCCUPANCY, Occupancy.VACANT.name(), Occupancy.OCCUPIED.name(), "FRONT_OFFICE", override,
                override ? "GM_OVERRIDE" : "CHECK_IN", note, stayRef, actor, inspection, null);
        if (override) {
            audit.record(actor, "ROOM_CHECKIN_OVERRIDE", "ROOM", id, Map.of("roomStatus", now.name()), Map.of("occupancy", "OCCUPIED"), note);
        }
        return state(id);
    }

    @Transactional
    public RoomState checkOut(UUID id, String stayRef, Actor actor) {
        requireStay(stayRef);
        Row row = lock(id);
        if (row.occupancy == Occupancy.VACANT) {
            Integer done = jdbc.queryForObject("""
                    SELECT count(*) FROM rooms.room_status_history
                    WHERE room_id = ? AND dimension = 'OCCUPANCY' AND to_value = 'VACANT' AND stay_ref = ?""", Integer.class, id, stayRef);
            if (done != null && done > 0) return state(id);   // already checked out
            throw new ApiException(HttpStatus.CONFLICT, "NOT_OCCUPIED", "Room " + row.number + " has no guest to check out.");
        }
        if (!stayRef.equals(row.stayRef))
            throw new ApiException(HttpStatus.CONFLICT, "STAY_MISMATCH", "Room " + row.number + " is occupied by another stay.");
        boolean inspection = RoomService.inspectionRequired(jdbc);
        apply(row, Dimension.OCCUPANCY, Occupancy.OCCUPIED.name(), Occupancy.VACANT.name(), "FRONT_OFFICE", false, "CHECK_OUT",
                null, stayRef, actor, inspection, null);
        Row vacant = lock(id);
        if (vacant.housekeeping != Housekeeping.DIRTY) {
            apply(vacant, Dimension.HOUSEKEEPING, vacant.housekeeping.name(), Housekeeping.DIRTY.name(), "FRONT_OFFICE", false,
                    "CHECK_OUT", null, stayRef, actor, inspection, "CHECKOUT");
        } else {
            cleaningRequired(id, "CHECKOUT");
        }
        return state(id);
    }

    // ---------------------------------------------------------------- blocks (2.3-M4)

    /**
     * Sets the service part for a room block (D-472, D-476). Coming back IN_SERVICE the room needs cleaning: housekeeping
     * becomes DIRTY (or stays DIRTY) and {@code CleaningRequired(AFTER_BLOCK)} goes out. Runs in the caller's transaction.
     */
    void service(UUID id, Service to, Actor actor, String source, String reasonCode, String note) {
        Row row = lock(id);
        if (row.service == to) return;
        boolean inspection = RoomService.inspectionRequired(jdbc);
        apply(row, Dimension.SERVICE, row.service.name(), to.name(), source, false, reasonCode, note, null, actor, inspection, null);
        if (to != Service.IN_SERVICE) return;
        Row back = lock(id);
        if (back.housekeeping != Housekeeping.DIRTY) {
            apply(back, Dimension.HOUSEKEEPING, back.housekeeping.name(), Housekeeping.DIRTY.name(), source, false, "AFTER_BLOCK",
                    null, null, actor, inspection, "AFTER_BLOCK");
        } else {
            cleaningRequired(id, "AFTER_BLOCK");
        }
    }

    // ---------------------------------------------------------------- reads

    @Transactional(readOnly = true)
    public List<HistoryEntry> history(UUID id, int limit) {
        lockFree(id);
        return jdbc.query("""
                SELECT id, dimension, from_value, to_value, derived_before, derived_after, source, override, reason_code, note,
                       actor_label, at FROM rooms.room_status_history WHERE room_id = ? ORDER BY at DESC, id LIMIT ?""",
                (rs, i) -> new HistoryEntry(rs.getObject("id", UUID.class), rs.getString("dimension"), rs.getString("from_value"),
                        rs.getString("to_value"), rs.getString("derived_before"), rs.getString("derived_after"), rs.getString("source"),
                        rs.getBoolean("override"), rs.getString("reason_code"), rs.getString("note"), rs.getString("actor_label"),
                        rs.getTimestamp("at").toInstant()),
                id, Math.max(1, Math.min(limit, 200)));
    }

    @Transactional(readOnly = true)
    public StatusSummary summary() {
        boolean inspection = RoomService.inspectionRequired(jdbc);
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (RoomStatus s : RoomStatus.values()) counts.put(s.name(), 0);
        List<RoomStatus> all = jdbc.query("SELECT occupancy, housekeeping, service FROM rooms.room WHERE status = 'ACTIVE'",
                (rs, i) -> RoomStatus.derive(Occupancy.valueOf(rs.getString(1)), Housekeeping.valueOf(rs.getString(2)),
                        Service.valueOf(rs.getString(3)), inspection));
        all.forEach(s -> counts.merge(s.name(), 1, Integer::sum));
        return new StatusSummary(all.size(), counts);
    }

    // ---------------------------------------------------------------- the one place a status changes

    private void apply(Row row, Dimension dimension, String from, String to, String source, boolean override, String reasonCode,
                       String note, String stayRef, Actor actor, boolean inspection, String cleaning) {
        Occupancy occupancy = dimension == Dimension.OCCUPANCY ? Occupancy.valueOf(to) : row.occupancy;
        Housekeeping housekeeping = dimension == Dimension.HOUSEKEEPING ? Housekeeping.valueOf(to) : row.housekeeping;
        RoomStatus before = row.derived(inspection);
        Service service = dimension == Dimension.SERVICE ? Service.valueOf(to) : row.service;
        RoomStatus after = RoomStatus.derive(occupancy, housekeeping, service, inspection);
        Instant at = clock.instant();
        Timestamp ts = Timestamp.from(at);
        if (dimension == Dimension.OCCUPANCY) {
            jdbc.update("""
                    UPDATE rooms.room SET occupancy = ?, stay_ref = ?, status_version = status_version + 1, status_changed_at = ?
                    WHERE id = ?""", to, occupancy == Occupancy.OCCUPIED ? stayRef : null, ts, row.id);
        } else if (dimension == Dimension.SERVICE) {
            jdbc.update("UPDATE rooms.room SET service = ?, status_version = status_version + 1, status_changed_at = ? WHERE id = ?",
                    to, ts, row.id);
        } else {
            jdbc.update("UPDATE rooms.room SET housekeeping = ?, status_version = status_version + 1, status_changed_at = ? WHERE id = ?",
                    to, ts, row.id);
        }
        jdbc.update("""
                INSERT INTO rooms.room_status_history (id, room_id, dimension, from_value, to_value, derived_before, derived_after,
                    source, override, reason_code, note, stay_ref, actor_sub, actor_label, at, correlation_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                UUID.randomUUID(), row.id, dimension.name(), from, to, before.name(), after.name(), source, override, reasonCode, note,
                stayRef, actor.sub(), actor.label(), ts, CorrelationIdFilter.current());

        Map<String, Object> changed = new LinkedHashMap<>();
        changed.put("roomId", row.id.toString());
        changed.put("number", row.number);
        changed.put("dimension", dimension.name());
        changed.put("from", from);
        changed.put("to", to);
        changed.put("derived", after.name());
        changed.put("source", source);
        changed.put("at", at.toString());
        event(row.id, "RoomStatusChanged", changed);
        publisher.publishEvent(new RoomChanged(row.id));   // the live board, after commit (2.3-M5, D-479)
        if (after == RoomStatus.READY && before != RoomStatus.READY) {
            Map<String, Object> ready = new LinkedHashMap<>();
            ready.put("roomId", row.id.toString());
            ready.put("roomTypeId", row.roomTypeId.toString());
            ready.put("at", at.toString());
            event(row.id, "RoomReady", ready);
        }
        if (housekeeping == Housekeeping.DIRTY && dimension == Dimension.HOUSEKEEPING && cleaning != null) cleaningRequired(row.id, cleaning);
    }

    private void cleaningRequired(UUID id, String reason) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("roomId", id.toString());
        p.put("reason", reason);
        p.put("at", clock.instant().toString());
        event(id, "CleaningRequired", p);
    }

    private void event(UUID roomId, String type, Map<String, Object> payload) {
        outbox.write(new NewEvent(CapacityEvents.TOPIC, "Room", roomId.toString(), type, 1, payload, CorrelationIdFilter.current()));
    }

    // ---------------------------------------------------------------- helpers

    private Row lock(UUID id) {
        List<Row> rows = jdbc.query("""
                SELECT id, number, room_type_id, occupancy, housekeeping, service, status, status_version, stay_ref
                FROM rooms.room WHERE id = ? FOR UPDATE""",
                (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getString("number"), rs.getObject("room_type_id", UUID.class),
                        Occupancy.valueOf(rs.getString("occupancy")), Housekeeping.valueOf(rs.getString("housekeeping")),
                        Service.valueOf(rs.getString("service")), "ACTIVE".equals(rs.getString("status")), rs.getInt("status_version"),
                        rs.getString("stay_ref")), id);
        if (rows.isEmpty()) throw ApiException.notFound("Room");
        return rows.getFirst();
    }

    private void lockFree(UUID id) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM rooms.room WHERE id = ?", Integer.class, id);
        if (n == null || n == 0) throw ApiException.notFound("Room");
    }

    private RoomState state(UUID id) {
        boolean inspection = RoomService.inspectionRequired(jdbc);
        Row r = jdbc.query("SELECT id, number, room_type_id, occupancy, housekeeping, service, status, status_version, stay_ref FROM rooms.room WHERE id = ?",
                (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getString("number"), rs.getObject("room_type_id", UUID.class),
                        Occupancy.valueOf(rs.getString("occupancy")), Housekeeping.valueOf(rs.getString("housekeeping")),
                        Service.valueOf(rs.getString("service")), "ACTIVE".equals(rs.getString("status")), rs.getInt("status_version"),
                        rs.getString("stay_ref")), id).getFirst();
        return new RoomState(r.id, r.number, r.occupancy, r.housekeeping, r.service, r.derived(inspection), r.statusVersion);
    }

    private static void requireStay(String stayRef) {
        if (stayRef == null || stayRef.isBlank() || stayRef.length() > 64) throw ApiException.invalid(Map.of("stayRef", "INVALID"));
    }

    private static Housekeeping parse(String s) {
        if (s == null) return null;
        try {
            return Housekeeping.valueOf(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
