package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.RoomStatus;
import com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping;
import com.quantumclk.erp.pms.rooms.RoomStatus.Occupancy;
import com.quantumclk.erp.pms.rooms.RoomStatus.Service;
import com.quantumclk.erp.pms.rooms.internal.BoardDtos.BlocksSummary;
import com.quantumclk.erp.pms.rooms.internal.BoardDtos.Board;
import com.quantumclk.erp.pms.rooms.internal.BoardDtos.InspectionQueue;
import com.quantumclk.erp.pms.rooms.internal.BoardDtos.NextBlock;
import com.quantumclk.erp.pms.rooms.internal.BoardDtos.PhoneRoom;
import com.quantumclk.erp.pms.rooms.internal.BoardDtos.QueueRow;
import com.quantumclk.erp.pms.rooms.internal.BoardDtos.Tile;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.AllowedChange;
import com.quantumclk.erp.pms.shared.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Reads for the room board, the drawer's block counts, the inspection queue and the housekeeper's phone list (2.3-M5 plan
 * §3.1, §3.3, §3.4; D-478, D-480). Read-only: every change still goes through {@link StatusService} and the block service.
 */
@org.springframework.stereotype.Service
class BoardService {
    private final JdbcTemplate jdbc;
    private final Clock clock;

    BoardService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** A board row before the caller's allowed changes are added; the stream turns one row into tiles for many people. */
    record Raw(UUID id, String number, UUID roomTypeId, String typeCode, String typeName, UUID zoneId, String zoneName, String floor,
               Occupancy occupancy, Housekeeping housekeeping, Service service, int statusVersion, LocalDate blockedUntil,
               Instant since, NextBlock nextBlock, boolean inspection) {
        RoomStatus derived() {
            return RoomStatus.derive(occupancy, housekeeping, service, inspection);
        }

        Tile tile(Set<String> held) {
            List<AllowedChange> allowed = StatusRules.allowed(housekeeping, inspection, held).stream()
                    .map(c -> new AllowedChange(c.to().name(), c.reasonRequired())).toList();
            return new Tile(id, number, roomTypeId, typeCode, typeName, zoneId, zoneName, floor, derived().name(), occupancy.name(),
                    housekeeping.name(), service.name(), statusVersion, allowed, blockedUntil, since, nextBlock);
        }

        boolean needsCleaning() {
            return service == Service.IN_SERVICE && (housekeeping == Housekeeping.DIRTY || housekeeping == Housekeeping.CLEANING);
        }

        PhoneRoom phone() {
            return new PhoneRoom(id, number, typeName, zoneName, floor, housekeeping.name(), occupancy == Occupancy.OCCUPIED,
                    statusVersion, needsCleaning());
        }
    }

    private static final String SELECT = """
            SELECT r.id, r.number, r.room_type_id, t.code AS type_code, t.name AS type_name, r.zone_id, z.name AS zone_name, r.floor,
                   r.occupancy, r.housekeeping, r.service, r.status_version, coalesce(r.status_changed_at, r.created_at) AS since,
                   (SELECT max(b.to_date) FROM rooms.room_block b WHERE b.room_id = r.id AND b.state = 'ACTIVE') AS blocked_until,
                   nb.kind AS nb_kind, nb.from_date AS nb_from, nb.to_date AS nb_to
            FROM rooms.room r
            JOIN rooms.room_type t ON t.id = r.room_type_id
            JOIN rooms.room_zone z ON z.id = r.zone_id
            LEFT JOIN LATERAL (SELECT b.kind, b.from_date, b.to_date FROM rooms.room_block b
                               WHERE b.room_id = r.id AND b.state = 'SCHEDULED' ORDER BY b.from_date LIMIT 1) nb ON true
            WHERE r.status = 'ACTIVE'
            """;
    private static final String ORDER = " ORDER BY z.sort, z.name, r.floor NULLS LAST, lower(r.number)";

    // ---------------------------------------------------------------- board

    @Transactional(readOnly = true)
    public Board board(UUID zoneId, String floor, UUID roomTypeId, String roomStatus) {
        RoomStatus wanted = null;
        if (roomStatus != null && !roomStatus.isBlank()) {
            try {
                wanted = RoomStatus.valueOf(roomStatus);
            } catch (IllegalArgumentException e) {
                throw ApiException.invalid(Map.of("roomStatus", "INVALID"));
            }
        }
        StringBuilder where = new StringBuilder();
        List<Object> args = new ArrayList<>();
        if (zoneId != null) { where.append(" AND r.zone_id = ?"); args.add(zoneId); }
        if (floor != null && !floor.isBlank()) { where.append(" AND r.floor = ?"); args.add(floor); }
        if (roomTypeId != null) { where.append(" AND r.room_type_id = ?"); args.add(roomTypeId); }
        List<Raw> rows = raws(where.toString(), args);

        Map<String, Integer> counts = new LinkedHashMap<>();
        for (RoomStatus s : RoomStatus.values()) counts.put(s.name(), 0);
        rows.forEach(r -> counts.merge(r.derived().name(), 1, Integer::sum));
        Set<String> held = Held.now();
        RoomStatus only = wanted;
        List<Tile> tiles = rows.stream().filter(r -> only == null || r.derived() == only).map(r -> r.tile(held)).toList();
        return new Board(rows.size(), counts, tiles);
    }

    /** One active room as a board row; empty when it doesn't exist or is archived (the board drops it). */
    Optional<Raw> raw(UUID id) {
        return raws(" AND r.id = ?", List.of(id)).stream().findFirst();
    }

    private List<Raw> raws(String where, List<Object> args) {
        boolean inspection = RoomService.inspectionRequired(jdbc);
        return jdbc.query(SELECT + where + ORDER, (rs, i) -> raw(rs, inspection), args.toArray());
    }

    private static Raw raw(ResultSet rs, boolean inspection) throws SQLException {
        String kind = rs.getString("nb_kind");
        NextBlock next = kind == null ? null
                : new NextBlock(kind, rs.getObject("nb_from", LocalDate.class), rs.getObject("nb_to", LocalDate.class));
        return new Raw(rs.getObject("id", UUID.class), rs.getString("number"), rs.getObject("room_type_id", UUID.class),
                rs.getString("type_code"), rs.getString("type_name"), rs.getObject("zone_id", UUID.class), rs.getString("zone_name"),
                rs.getString("floor"), Occupancy.valueOf(rs.getString("occupancy")), Housekeeping.valueOf(rs.getString("housekeeping")),
                Service.valueOf(rs.getString("service")), rs.getInt("status_version"), rs.getObject("blocked_until", LocalDate.class),
                rs.getTimestamp("since").toInstant(), next, inspection);
    }

    // ---------------------------------------------------------------- drawer (D-240)

    @Transactional(readOnly = true)
    public BlocksSummary blocksSummary(UUID roomId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM rooms.room WHERE id = ?", Integer.class, roomId);
        if (n == null || n == 0) throw ApiException.notFound("Room");
        LocalDate today = LocalDate.now(clock);
        return jdbc.queryForObject("""
                SELECT count(*) FILTER (WHERE state <> 'CANCELLED' AND from_date <= ? AND to_date >= ?) AS last30,
                       count(*) FILTER (WHERE state <> 'CANCELLED' AND from_date <= ? AND to_date >= ?) AS last90,
                       count(*) FILTER (WHERE state = 'SCHEDULED' AND from_date > ?) AS upcoming
                FROM rooms.room_block WHERE room_id = ?""",
                (rs, i) -> new BlocksSummary(rs.getInt("last30"), rs.getInt("last90"), rs.getInt("upcoming")),
                today, today.minusDays(30), today, today.minusDays(90), today, roomId);
    }

    // ---------------------------------------------------------------- housekeeping

    @Transactional(readOnly = true)
    public InspectionQueue inspectionQueue() {
        if (!RoomService.inspectionRequired(jdbc)) return new InspectionQueue(false, List.of());
        List<QueueRow> rows = jdbc.query("""
                SELECT r.id, r.number, t.name AS type_name, z.name AS zone_name, r.floor, r.status_version,
                       coalesce(r.status_changed_at, r.created_at) AS since,
                       (SELECT h.actor_label FROM rooms.room_status_history h WHERE h.room_id = r.id AND h.dimension = 'HOUSEKEEPING'
                          AND h.to_value = 'CLEAN' ORDER BY h.at DESC LIMIT 1) AS cleaned_by
                FROM rooms.room r JOIN rooms.room_type t ON t.id = r.room_type_id JOIN rooms.room_zone z ON z.id = r.zone_id
                WHERE r.status = 'ACTIVE' AND r.occupancy = 'VACANT' AND r.service = 'IN_SERVICE' AND r.housekeeping = 'CLEAN'
                ORDER BY since, lower(r.number)""",
                (rs, i) -> new QueueRow(rs.getObject("id", UUID.class), rs.getString("number"), rs.getString("type_name"),
                        rs.getString("zone_name"), rs.getString("floor"), rs.getTimestamp("since").toInstant(), rs.getString("cleaned_by"),
                        rs.getInt("status_version")));
        return new InspectionQueue(true, rows);
    }

    /** Rooms to clean (D-480: every one until 2.4 assigns tasks), the ones being cleaned first. */
    @Transactional(readOnly = true)
    public List<PhoneRoom> phoneRooms() {
        return raws(" AND r.service = 'IN_SERVICE' AND r.housekeeping IN ('DIRTY', 'CLEANING')", List.of()).stream()
                .sorted((a, b) -> Boolean.compare(b.housekeeping() == Housekeeping.CLEANING, a.housekeeping() == Housekeeping.CLEANING))
                .map(Raw::phone).toList();
    }
}
