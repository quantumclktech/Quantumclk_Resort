package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.events.NewEvent;
import com.quantumclk.erp.events.OutboxWriter;
import com.quantumclk.erp.pms.rooms.RoomBlock;
import com.quantumclk.erp.pms.rooms.RoomBlockListener;
import com.quantumclk.erp.pms.rooms.RoomStatus.Service;
import com.quantumclk.erp.pms.rooms.internal.BlockDtos.BlockView;
import com.quantumclk.erp.pms.rooms.internal.BlockDtos.EndBlock;
import com.quantumclk.erp.pms.rooms.internal.BlockDtos.Extend;
import com.quantumclk.erp.pms.rooms.internal.BlockDtos.NewBlock;
import com.quantumclk.erp.pms.shared.Actor;
import com.quantumclk.erp.pms.shared.ApiException;
import com.quantumclk.erp.pms.shared.AuditLog;
import com.quantumclk.erp.pms.shared.CorrelationIdFilter;
import com.quantumclk.erp.pms.shared.Idempotency;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Room blocks (2.3-M4 plan §3.1–§3.6; D-472…D-476). Each action is one transaction: the block row, the room's service
 * status (through {@link StatusService}, so history and status events stay in one place), the audit row, the stock
 * listeners (none until 2.1-A4) and the block events. Lock order: block row, then room row.
 */
@org.springframework.stereotype.Service
class BlockService {
    static final Actor JOB = new Actor("system:block-job", "system:block-job");

    private final JdbcTemplate jdbc;
    private final StatusService status;
    private final AuditLog audit;
    private final OutboxWriter outbox;
    private final Idempotency idempotency;
    private final List<RoomBlockListener> listeners;
    private final Clock clock;
    private final ApplicationEventPublisher publisher;

    BlockService(JdbcTemplate jdbc, StatusService status, AuditLog audit, OutboxWriter outbox, Idempotency idempotency,
                 List<RoomBlockListener> listeners, Clock clock, ApplicationEventPublisher publisher) {
        this.publisher = publisher;
        this.jdbc = jdbc;
        this.status = status;
        this.audit = audit;
        this.outbox = outbox;
        this.idempotency = idempotency;
        this.listeners = listeners;
        this.clock = clock;
    }

    /** A block row with what the rules need. */
    private record Blk(UUID id, UUID roomId, UUID roomTypeId, String number, String kind, LocalDate from, LocalDate to,
                       String reasonCode, String state, int version) {
        RoomBlock api(LocalDate freedFrom) {
            return new RoomBlock(id, roomId, roomTypeId, number, kind, from, to, state, freedFrom);
        }
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    // ---------------------------------------------------------------- create

    public BlockView create(Actor actor, UUID key, NewBlock req) {
        return idempotency.run(actor, key, req, BlockView.class, () -> view(doCreate(actor, req)));
    }

    private UUID doCreate(Actor actor, NewBlock req) {
        LocalDate today = today();
        Map<String, String> fields = new LinkedHashMap<>();
        LocalDate from = date(req.from(), "from", fields), to = date(req.to(), "to", fields);
        BlockRules.check(req.kind(), from, to, req.reasonCode(), req.note(), today).forEach(fields::putIfAbsent);
        if (req.roomId() == null) fields.put("roomId", "REQUIRED");
        if (!fields.isEmpty()) throw ApiException.invalid(fields);

        List<Map<String, Object>> rooms = jdbc.queryForList(
                "SELECT number, room_type_id, status, occupancy FROM rooms.room WHERE id = ? FOR UPDATE", req.roomId());
        if (rooms.isEmpty()) throw ApiException.notFound("Room");
        Map<String, Object> room = rooms.getFirst();
        String number = (String) room.get("number");
        if (!"ACTIVE".equals(room.get("status")))
            throw new ApiException(HttpStatus.CONFLICT, "ARCHIVED", "Room " + number + " is archived.");
        boolean startsNow = !from.isAfter(today);
        if (startsNow && "OCCUPIED".equals(room.get("occupancy")))
            throw new ApiException(HttpStatus.CONFLICT, "ROOM_OCCUPIED",
                    "A guest is staying in room " + number + ". Check them out or move them first, or block it from a later date.");
        refuseOverlap(req.roomId(), null, from, to);

        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        String note = req.note() == null || req.note().isBlank() ? null : req.note().strip();
        jdbc.update("""
                INSERT INTO rooms.room_block (id, room_id, kind, from_date, to_date, reason_code, note, state, created_by_sub,
                    created_by_label, created_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1)""",
                id, req.roomId(), req.kind(), from, to, req.reasonCode(), note, startsNow ? "ACTIVE" : "SCHEDULED",
                actor.sub(), actor.label(), Timestamp.from(now));
        Blk b = lock(id);
        audit.record(actor, "ROOM_BLOCK_CREATED", "ROOM_BLOCK", id, null,
                Map.of("room", number, "kind", b.kind, "from", from.toString(), "to", to.toString(), "reasonCode", b.reasonCode), note);
        listeners.forEach(l -> l.onBlocked(b.api(null)));
        blocked(b);
        if (startsNow) status.service(b.roomId, service(b.kind), actor, "USER", b.reasonCode, null);
        return id;
    }

    // ---------------------------------------------------------------- extend, release, cancel

    @Transactional
    public BlockView extend(Actor actor, UUID id, Extend req) {
        Map<String, String> fields = new LinkedHashMap<>();
        LocalDate to = date(req.to(), "to", fields);
        if (req.version() == null) fields.put("version", "REQUIRED");
        if (!fields.isEmpty()) throw ApiException.invalid(fields);
        Blk b = open(id, "extend", req.version());
        Map<String, String> bad = BlockRules.checkExtend(b.to, to);
        if (!bad.isEmpty()) throw ApiException.invalid(bad);
        jdbc.queryForList("SELECT id FROM rooms.room WHERE id = ? FOR UPDATE", b.roomId);
        refuseOverlap(b.roomId, b.id, b.from, to);
        jdbc.update("UPDATE rooms.room_block SET to_date = ?, version = version + 1 WHERE id = ?", to, id);
        Blk after = lock(id);
        audit.record(actor, "ROOM_BLOCK_EXTENDED", "ROOM_BLOCK", id, Map.of("to", b.to.toString()), Map.of("to", to.toString()), null);
        listeners.forEach(l -> l.onExtended(after.api(null), b.to));
        blocked(after);
        return view(id);
    }

    @Transactional
    public BlockView release(Actor actor, UUID id, EndBlock req) {
        String reason = reason(req);
        Blk b = open(id, "release", req.version());
        finish(b, actor, "USER", "RELEASED", reason, today(), "ROOM_BLOCK_RELEASED");
        return view(id);
    }

    @Transactional
    public BlockView cancel(Actor actor, UUID id, EndBlock req) {
        String reason = reason(req);
        Blk b = open(id, "cancel", req.version());
        finish(b, actor, "USER", "CANCELLED", reason, b.from, "ROOM_BLOCK_CANCELLED");
        return view(id);
    }

    // ---------------------------------------------------------------- the job (each call in its own transaction)

    /** Starts a planned block if it is due; false if another run or a user got there first. */
    boolean start(UUID id, LocalDate today) {
        Blk b = lock(id);
        if (!BlockRules.dueToStart(b.state, b.from, today)) return false;
        jdbc.update("UPDATE rooms.room_block SET state = 'ACTIVE', version = version + 1 WHERE id = ?", id);
        status.service(b.roomId, service(b.kind), JOB, "SYSTEM", b.reasonCode, null);
        return true;
    }

    /** Ends a running block after its last day; false if it isn't due or was already ended. */
    boolean end(UUID id, LocalDate today) {
        Blk b = lock(id);
        if (!BlockRules.dueToEnd(b.state, b.to, today)) return false;
        finish(b, JOB, "SYSTEM", "RELEASED", "After its last day", b.to.plusDays(1), "ROOM_BLOCK_RELEASED");
        return true;
    }

    List<UUID> dueToStart(LocalDate today) {
        return jdbc.queryForList("SELECT id FROM rooms.room_block WHERE state = 'SCHEDULED' AND from_date <= ? ORDER BY from_date",
                UUID.class, today);
    }

    List<UUID> dueToEnd(LocalDate today) {
        return jdbc.queryForList("SELECT id FROM rooms.room_block WHERE state = 'ACTIVE' AND to_date < ? ORDER BY to_date",
                UUID.class, today);
    }

    // ---------------------------------------------------------------- reads

    @Transactional(readOnly = true)
    public List<BlockView> list(String state, UUID roomId, LocalDate from, LocalDate to) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (state == null || state.isBlank()) where.append(" AND b.state IN ('SCHEDULED', 'ACTIVE')");
        else if (!"ALL".equals(state)) {
            where.append(" AND b.state = ?");
            args.add(state);
        }
        if (roomId != null) {
            where.append(" AND b.room_id = ?");
            args.add(roomId);
        }
        if (from != null) {
            where.append(" AND b.to_date >= ?");
            args.add(from);
        }
        if (to != null) {
            where.append(" AND b.from_date <= ?");
            args.add(to);
        }
        return views(where + " ORDER BY b.from_date, r.number", args.toArray());
    }

    BlockView view(UUID id) {
        List<BlockView> v = views(" WHERE b.id = ?", id);
        if (v.isEmpty()) throw ApiException.notFound("Room block");
        return v.getFirst();
    }

    List<RoomBlock> openOutOfOrder(LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT b.id, b.room_id, r.room_type_id, r.number, b.kind, b.from_date, b.to_date, b.reason_code, b.state, b.version
                FROM rooms.room_block b JOIN rooms.room r ON r.id = b.room_id
                WHERE b.kind = 'OOO' AND b.state IN ('SCHEDULED', 'ACTIVE') AND b.from_date <= ? AND b.to_date >= ?
                ORDER BY b.from_date""", (rs, i) -> blk(rs).api(null), to, from);
    }

    private List<BlockView> views(String where, Object... args) {
        LocalDate today = today();
        return jdbc.query("""
                SELECT b.*, r.number, r.room_type_id, t.name AS type_name FROM rooms.room_block b
                JOIN rooms.room r ON r.id = b.room_id JOIN rooms.room_type t ON t.id = r.room_type_id""" + where,
                (rs, i) -> {
                    LocalDate from = rs.getObject("from_date", LocalDate.class);
                    String state = rs.getString("state");
                    Timestamp ended = rs.getTimestamp("ended_at");
                    return new BlockView(rs.getObject("id", UUID.class), rs.getObject("room_id", UUID.class), rs.getString("number"),
                            rs.getObject("room_type_id", UUID.class), rs.getString("type_name"), rs.getString("kind"), from,
                            rs.getObject("to_date", LocalDate.class), rs.getString("reason_code"), rs.getString("note"), state,
                            rs.getString("created_by_label"), rs.getTimestamp("created_at").toInstant(), rs.getString("ended_by_label"),
                            ended == null ? null : ended.toInstant(), rs.getString("end_reason"),
                            BlockRules.dueToStart(state, from, today), rs.getInt("version"));
                }, args);
    }

    // ---------------------------------------------------------------- helpers

    private void finish(Blk b, Actor actor, String source, String newState, String reason, LocalDate freedFrom, String action) {
        jdbc.update("""
                UPDATE rooms.room_block SET state = ?, ended_by_sub = ?, ended_by_label = ?, ended_at = ?, ended_on = ?,
                    end_reason = ?, version = version + 1 WHERE id = ?""",
                newState, actor.sub(), actor.label(), Timestamp.from(clock.instant()), freedFrom, reason, b.id);
        if ("ACTIVE".equals(b.state)) status.service(b.roomId, Service.IN_SERVICE, actor, source, "BLOCK_END", null);
        audit.record(actor, action, "ROOM_BLOCK", b.id, Map.of("state", b.state), Map.of("state", newState), reason);
        Blk after = lock(b.id);
        listeners.forEach(l -> l.onUnblocked(after.api(freedFrom)));
        Map<String, Object> p = payload(after);
        p.put("reason", newState);
        p.put("freedFrom", freedFrom.toString());
        p.put("at", clock.instant().toString());
        event(b.roomId, "RoomUnblocked", p);
    }

    /** Locks the block and checks the action may run on it and the caller saw the latest version. */
    private Blk open(UUID id, String action, Integer version) {
        if (version == null) throw ApiException.invalid(Map.of("version", "REQUIRED"));
        Blk b = lock(id);
        BlockRules.refusal(action, b.state).ifPresent(code -> {
            throw new ApiException(HttpStatus.CONFLICT, code, switch (code) {
                case "ALREADY_STARTED" -> "This block has started. Release it instead.";
                case "NOT_ACTIVE" -> "Only a running block can be released.";
                default -> "This block has ended.";
            });
        });
        if (b.version != version) {
            String who = jdbc.queryForList("SELECT actor_label FROM pms.audit_event WHERE entity_id = ? ORDER BY occurred_at DESC LIMIT 1",
                    String.class, id).stream().findFirst().orElse("someone");
            throw new ApiException(HttpStatus.CONFLICT, "STALE", "This block was changed by " + who + ". Check again.");
        }
        return b;
    }

    private void refuseOverlap(UUID roomId, UUID except, LocalDate from, LocalDate to) {
        jdbc.query("""
                        SELECT id, from_date, to_date FROM rooms.room_block
                        WHERE room_id = ? AND state IN ('SCHEDULED', 'ACTIVE') AND from_date <= ? AND to_date >= ? AND id <> ?
                        ORDER BY from_date LIMIT 1""",
                (rs, i) -> Map.of("blockId", rs.getString("id"), "from", rs.getObject("from_date", LocalDate.class).toString(),
                        "to", rs.getObject("to_date", LocalDate.class).toString()),
                roomId, to, from, except == null ? new UUID(0, 0) : except).stream().findFirst().ifPresent(other -> {
            throw new ApiException(HttpStatus.CONFLICT, "BLOCK_OVERLAP",
                    "This room already has a block from " + other.get("from") + " to " + other.get("to") + ".", other);
        });
    }

    private Blk lock(UUID id) {
        List<Blk> rows = jdbc.query("""
                SELECT b.id, b.room_id, r.room_type_id, r.number, b.kind, b.from_date, b.to_date, b.reason_code, b.state, b.version
                FROM rooms.room_block b JOIN rooms.room r ON r.id = b.room_id WHERE b.id = ? FOR UPDATE OF b""", (rs, i) -> blk(rs), id);
        if (rows.isEmpty()) throw ApiException.notFound("Room block");
        return rows.getFirst();
    }

    private static Blk blk(ResultSet rs) throws SQLException {
        return new Blk(rs.getObject("id", UUID.class), rs.getObject("room_id", UUID.class), rs.getObject("room_type_id", UUID.class),
                rs.getString("number"), rs.getString("kind"), rs.getObject("from_date", LocalDate.class),
                rs.getObject("to_date", LocalDate.class), rs.getString("reason_code"), rs.getString("state"), rs.getInt("version"));
    }

    private void blocked(Blk b) {
        Map<String, Object> p = payload(b);
        p.put("at", clock.instant().toString());
        event(b.roomId, "RoomBlocked", p);
    }

    private static Map<String, Object> payload(Blk b) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("blockId", b.id.toString());
        p.put("roomId", b.roomId.toString());
        p.put("roomTypeId", b.roomTypeId.toString());
        p.put("kind", b.kind);
        p.put("from", b.from.toString());
        p.put("to", b.to.toString());
        return p;
    }

    private void event(UUID roomId, String type, Map<String, Object> payload) {
        outbox.write(new NewEvent(CapacityEvents.TOPIC, "Room", roomId.toString(), type, 1, payload, CorrelationIdFilter.current()));
        publisher.publishEvent(new RoomChanged(roomId));   // next/current block on the live board (2.3-M5)
    }

    private static Service service(String kind) {
        return "OOO".equals(kind) ? Service.OUT_OF_ORDER : Service.OUT_OF_SERVICE;
    }

    private static String reason(EndBlock req) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (req.reason() == null || req.reason().isBlank()) fields.put("reason", "REQUIRED");
        else if (req.reason().length() > 500) fields.put("reason", "TOO_LONG");
        if (req.version() == null) fields.put("version", "REQUIRED");
        if (!fields.isEmpty()) throw ApiException.invalid(fields);
        return req.reason().strip();
    }

    private static LocalDate date(String s, String field, Map<String, String> fields) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            fields.put(field, "INVALID");
            return null;
        }
    }
}
