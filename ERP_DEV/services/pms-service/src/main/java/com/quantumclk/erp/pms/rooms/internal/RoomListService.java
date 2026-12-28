package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.internal.RoomDtos.NamedEdit;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.NamedView;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.TypeEdit;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.TypeView;
import com.quantumclk.erp.pms.shared.Actor;
import com.quantumclk.erp.pms.shared.ApiException;
import com.quantumclk.erp.pms.shared.AuditLog;
import org.springframework.http.HttpStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The lists rooms are built from (plan §3.1, D-464): room categories, zones and features (same shape: code, name,
 * sort, status) and room types. Nothing is deleted; archive hides an entry from new choices and is refused while it
 * is still used. A code is made from the name once and then never changes, because events and reports carry it.
 */
@Service
class RoomListService {

    /** The three simple lists. {@code usedBy} counts what still uses an entry; archiving waits until it is 0. */
    enum Kind {
        CATEGORY("room_category", "ROOM_CATEGORY", "room category",
                "SELECT count(*) FROM rooms.room_type WHERE category_id = ? AND status = 'ACTIVE'", " room types"),
        ZONE("room_zone", "ROOM_ZONE", "zone",
                "SELECT count(*) FROM rooms.room WHERE zone_id = ? AND status = 'ACTIVE'", null),
        FEATURE("room_feature", "ROOM_FEATURE", "feature",
                "SELECT count(*) FROM rooms.room_feature_link l JOIN rooms.room r ON r.id = l.room_id WHERE l.feature_id = ? AND r.status = 'ACTIVE'", null);

        final String table;
        final String entity;
        final String label;
        final String usedBy;
        final String unit;   // null = rooms

        Kind(String table, String entity, String label, String usedBy, String unit) {
            this.table = table;
            this.entity = entity;
            this.label = label;
            this.usedBy = usedBy;
            this.unit = unit;
        }

        String uses(long n) {
            return unit == null ? Checks.rooms(n) : n + (n == 1 ? unit.substring(0, unit.length() - 1) : unit);
        }
    }

    private final JdbcTemplate jdbc;
    private final AuditLog audit;
    private final CapacityEvents events;
    private final Clock clock;
    private final ApplicationEventPublisher publisher;

    RoomListService(JdbcTemplate jdbc, AuditLog audit, CapacityEvents events, Clock clock, ApplicationEventPublisher publisher) {
        this.publisher = publisher;
        this.jdbc = jdbc;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- categories, zones, features

    @Transactional(readOnly = true)
    public List<NamedView> list(Kind kind) {
        return jdbc.query("SELECT id, code, name, sort, status, version FROM rooms." + kind.table + " ORDER BY sort, name",
                (rs, i) -> new NamedView(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getInt("sort"), rs.getString("status"), rs.getInt("version")));
    }

    @Transactional
    public NamedView create(Actor actor, Kind kind, NamedEdit e) {
        Map<String, String> fields = new LinkedHashMap<>();
        Checks.name(fields, "name", e.name());
        String code = code(fields, e.code(), e.name());
        if (!fields.isEmpty()) throw ApiException.invalid(fields);
        refuseDuplicate(kind.table, code, kind.label);
        UUID id = UUID.randomUUID();
        int sort = e.sort() != null ? e.sort() : nextSort(kind.table);
        jdbc.update("INSERT INTO rooms." + kind.table + " (id, code, name, sort) VALUES (?, ?, ?, ?)", id, code, e.name().strip(), sort);
        NamedView after = one(kind, id);
        audit.record(actor, kind.entity + "_CREATED", kind.entity, id, null, after, null);
        return after;
    }

    /** Rename or reorder. The code stays. */
    @Transactional
    public NamedView update(Actor actor, Kind kind, UUID id, NamedEdit e) {
        Map<String, String> fields = new LinkedHashMap<>();
        Checks.name(fields, "name", e.name());
        if (e.version() == null) fields.put("version", "REQUIRED");
        if (!fields.isEmpty()) throw ApiException.invalid(fields);
        NamedView before = lock(kind, id);
        if (before.version() != e.version()) throw stale();
        jdbc.update("UPDATE rooms." + kind.table + " SET name = ?, sort = ?, version = version + 1, updated_at = ? WHERE id = ?",
                e.name().strip(), e.sort() != null ? e.sort() : before.sort(), now(), id);
        NamedView after = one(kind, id);
        audit.record(actor, kind.entity + "_UPDATED", kind.entity, id, before, after, null);
        publisher.publishEvent(new RoomChanged(null));   // a renamed zone shows on the boards (2.3-M5)
        return after;
    }

    @Transactional
    public NamedView archive(Actor actor, Kind kind, UUID id, String reason) {
        String why = RoomService.requireReason(reason);
        NamedView before = lock(kind, id);
        if (!"ACTIVE".equals(before.status())) throw new ApiException(HttpStatus.CONFLICT, "NOT_ACTIVE", "Already archived.");
        Integer used = jdbc.queryForObject(kind.usedBy, Integer.class, id);
        if (used != null && used > 0)
            throw new ApiException(HttpStatus.CONFLICT, "IN_USE", "This " + kind.label + " is still used by " + kind.uses(used)
                    + ". Move or archive them first.");
        return setStatus(actor, kind, id, before, "ARCHIVED", why);
    }

    @Transactional
    public NamedView restore(Actor actor, Kind kind, UUID id, String reason) {
        String why = RoomService.requireReason(reason);
        NamedView before = lock(kind, id);
        if (!"ARCHIVED".equals(before.status())) throw new ApiException(HttpStatus.CONFLICT, "NOT_ARCHIVED", "Not archived.");
        return setStatus(actor, kind, id, before, "ACTIVE", why);
    }

    private NamedView setStatus(Actor actor, Kind kind, UUID id, NamedView before, String status, String reason) {
        jdbc.update("UPDATE rooms." + kind.table + " SET status = ?, version = version + 1, updated_at = ? WHERE id = ?", status, now(), id);
        NamedView after = one(kind, id);
        audit.record(actor, kind.entity + (status.equals("ACTIVE") ? "_RESTORED" : "_ARCHIVED"), kind.entity, id,
                Map.of("status", before.status()), Map.of("status", status), reason);
        return after;
    }

    private NamedView one(Kind kind, UUID id) {
        return list(kind).stream().filter(v -> v.id().equals(id)).findFirst().orElseThrow(() -> ApiException.notFound(kind.label));
    }

    private NamedView lock(Kind kind, UUID id) {
        if (jdbc.queryForList("SELECT id FROM rooms." + kind.table + " WHERE id = ? FOR UPDATE", id).isEmpty())
            throw ApiException.notFound(kind.label);
        return one(kind, id);
    }

    // ---------------------------------------------------------------- room types

    @Transactional(readOnly = true)
    public List<TypeView> types() {
        return types("");
    }

    private List<TypeView> types(String where, Object... args) {
        return jdbc.query("""
                SELECT t.*, c.name AS category_name,
                       (SELECT count(*) FROM rooms.room r WHERE r.room_type_id = t.id AND r.status = 'ACTIVE') AS active
                FROM rooms.room_type t JOIN rooms.room_category c ON c.id = t.category_id
                """ + where + " ORDER BY t.sort, t.name",
                (rs, i) -> new TypeView(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getObject("category_id", UUID.class), rs.getString("category_name"), rs.getString("bed_config"),
                        rs.getInt("base_occupancy"), rs.getInt("max_adults"), rs.getInt("max_children"), rs.getInt("max_occupancy"),
                        rs.getBoolean("extra_bed_allowed"), (Integer) rs.getObject("planned_rooms"), rs.getInt("active"),
                        rs.getInt("sort"), rs.getString("status"), rs.getInt("version")), args);
    }

    private TypeView type(UUID id) {
        List<TypeView> t = types("WHERE t.id = ?", id);
        if (t.isEmpty()) throw ApiException.notFound("Room type");
        return t.getFirst();
    }

    @Transactional
    public TypeView createType(Actor actor, TypeEdit e) {
        Map<String, String> fields = checkType(e);
        String code = code(fields, e.code(), e.name());
        if (e.categoryId() != null && !activeCategory(e.categoryId())) fields.put("categoryId", "UNKNOWN");
        if (!fields.isEmpty()) throw ApiException.invalid(fields);
        refuseDuplicate("room_type", code, "room type");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO rooms.room_type (id, code, name, category_id, bed_config, base_occupancy, max_adults, max_children,
                                             max_occupancy, extra_bed_allowed, planned_rooms, sort)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, code, e.name().strip(), e.categoryId(), Checks.trim(e.bedConfig()), e.baseOccupancy(), e.maxAdults(),
                e.maxChildren() == null ? 0 : e.maxChildren(), e.maxOccupancy(), Boolean.TRUE.equals(e.extraBedAllowed()),
                e.plannedRooms(), e.sort() != null ? e.sort() : nextSort("room_type"));
        TypeView after = type(id);
        audit.record(actor, "ROOM_TYPE_CREATED", "ROOM_TYPE", id, null, after, null);
        events.changed(List.of(id));   // 0 rooms: inventory learns the type exists
        return after;
    }

    @Transactional
    public TypeView updateType(Actor actor, UUID id, TypeEdit e) {
        Map<String, String> fields = checkType(e);
        if (e.version() == null) fields.put("version", "REQUIRED");
        if (!fields.isEmpty()) throw ApiException.invalid(fields);
        lockType(id);
        TypeView before = type(id);
        if (before.version() != e.version()) throw stale();
        if (!e.categoryId().equals(before.categoryId()) && !activeCategory(e.categoryId()))
            throw ApiException.invalid(Map.of("categoryId", "UNKNOWN"));
        jdbc.update("""
                UPDATE rooms.room_type SET name = ?, category_id = ?, bed_config = ?, base_occupancy = ?, max_adults = ?,
                       max_children = ?, max_occupancy = ?, extra_bed_allowed = ?, planned_rooms = ?, sort = ?,
                       version = version + 1, updated_at = ? WHERE id = ?""",
                e.name().strip(), e.categoryId(), Checks.trim(e.bedConfig()), e.baseOccupancy(), e.maxAdults(),
                e.maxChildren() == null ? 0 : e.maxChildren(), e.maxOccupancy(), Boolean.TRUE.equals(e.extraBedAllowed()),
                e.plannedRooms(), e.sort() != null ? e.sort() : before.sort(), now(), id);
        TypeView after = type(id);
        audit.record(actor, "ROOM_TYPE_UPDATED", "ROOM_TYPE", id, before, after, null);
        publisher.publishEvent(new RoomChanged(null));
        return after;
    }

    @Transactional
    public TypeView archiveType(Actor actor, UUID id, String reason) {
        String why = RoomService.requireReason(reason);
        lockType(id);
        TypeView before = type(id);
        if (!"ACTIVE".equals(before.status())) throw new ApiException(HttpStatus.CONFLICT, "NOT_ACTIVE", "Already archived.");
        if (before.activeRooms() > 0)
            throw new ApiException(HttpStatus.CONFLICT, "IN_USE", "This room type still has " + Checks.rooms(before.activeRooms())
                    + ". Move or archive them first.");
        return typeStatus(actor, id, before, "ARCHIVED", why);
    }

    @Transactional
    public TypeView restoreType(Actor actor, UUID id, String reason) {
        String why = RoomService.requireReason(reason);
        lockType(id);
        TypeView before = type(id);
        if (!"ARCHIVED".equals(before.status())) throw new ApiException(HttpStatus.CONFLICT, "NOT_ARCHIVED", "Not archived.");
        if (!activeCategory(before.categoryId()))
            throw new ApiException(HttpStatus.CONFLICT, "PARENT_ARCHIVED", "Restore the room category first.");
        return typeStatus(actor, id, before, "ACTIVE", why);
    }

    private TypeView typeStatus(Actor actor, UUID id, TypeView before, String status, String reason) {
        jdbc.update("UPDATE rooms.room_type SET status = ?, version = version + 1, updated_at = ? WHERE id = ?", status, now(), id);
        audit.record(actor, status.equals("ACTIVE") ? "ROOM_TYPE_RESTORED" : "ROOM_TYPE_ARCHIVED", "ROOM_TYPE", id,
                Map.of("status", before.status()), Map.of("status", status), reason);
        return type(id);
    }

    private Map<String, String> checkType(TypeEdit e) {
        Map<String, String> fields = new LinkedHashMap<>();
        Checks.name(fields, "name", e.name());
        if (e.categoryId() == null) fields.put("categoryId", "REQUIRED");
        Checks.maxLength(fields, "bedConfig", e.bedConfig(), 80);
        Checks.occupancy(fields, "", e.baseOccupancy(), e.maxAdults(), e.maxChildren(), e.maxOccupancy(), e.plannedRooms());
        return fields;
    }

    private void lockType(UUID id) {
        if (jdbc.queryForList("SELECT id FROM rooms.room_type WHERE id = ? FOR UPDATE", id).isEmpty())
            throw ApiException.notFound("Room type");
    }

    private boolean activeCategory(UUID id) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM rooms.room_category WHERE id = ? AND status = 'ACTIVE'", Integer.class, id);
        return n != null && n > 0;
    }

    // ---------------------------------------------------------------- helpers

    private static String code(Map<String, String> fields, String given, String name) {
        if (given != null && !given.isBlank()) {
            if (!Checks.CODE.matcher(given).matches()) fields.put("code", "INVALID");
            return given;
        }
        return name == null || name.isBlank() ? null : Checks.code(name);
    }

    private void refuseDuplicate(String table, String code, String label) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM rooms." + table + " WHERE code = ?", Integer.class, code);
        if (n != null && n > 0)
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_NAME", "A " + label + " with this name already exists (code " + code + ").",
                    Map.of("name", "DUPLICATE"));
    }

    private int nextSort(String table) {
        Integer n = jdbc.queryForObject("SELECT coalesce(max(sort) + 1, 0) FROM rooms." + table, Integer.class);
        return n == null ? 0 : n;
    }

    private static ApiException stale() {
        return new ApiException(HttpStatus.CONFLICT, "STALE", "Someone else changed this. Reload and try again.");
    }

    private Timestamp now() {
        return Timestamp.from(clock.instant());
    }
}
