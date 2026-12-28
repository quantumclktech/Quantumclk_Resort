package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.RoomStatus;
import com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping;
import com.quantumclk.erp.pms.rooms.RoomStatus.Occupancy;
import com.quantumclk.erp.pms.rooms.RoomStatus.Service;
import com.quantumclk.erp.pms.rooms.RoomUsageCheck;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.AllowedChange;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.BulkRequest;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.BulkResult;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.DryRun;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.FeatureRef;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.NamedIn;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.Problem;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.RoomEdit;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.RoomIn;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.RoomView;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.SetupRequest;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.SetupResult;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.SetupStatus;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.TypeIn;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.TypeStatus;
import com.quantumclk.erp.pms.shared.Actor;
import com.quantumclk.erp.pms.shared.ApiException;
import com.quantumclk.erp.pms.shared.AuditLog;
import com.quantumclk.erp.pms.shared.Idempotency;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Rooms (room master for SOW ERP-02 / ERP-03, 2.3-M2 plan §3.1–§3.5): the guided setup save (D-463), bulk add, edit, archive and
 * restore. Every write is one transaction with its audit row and its capacity event. Room numbers are written under
 * one advisory lock, so the duplicate check before a save is the final word (the unique index is the backstop).
 */
@org.springframework.stereotype.Service
class RoomService {
    private static final long NUMBER_LOCK = 0x524f4f4dL;   // "ROOM"

    private final JdbcTemplate jdbc;
    private final AuditLog audit;
    private final Idempotency idempotency;
    private final CapacityEvents events;
    private final List<RoomUsageCheck> usageChecks;
    private final Clock clock;
    private final ApplicationEventPublisher publisher;

    RoomService(JdbcTemplate jdbc, AuditLog audit, Idempotency idempotency, CapacityEvents events,
                List<RoomUsageCheck> usageChecks, Clock clock, ApplicationEventPublisher publisher) {
        this.publisher = publisher;
        this.jdbc = jdbc;
        this.audit = audit;
        this.idempotency = idempotency;
        this.events = events;
        this.usageChecks = usageChecks;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- status and list

    @Transactional(readOnly = true)
    public SetupStatus setupStatus() {
        int rooms = count("SELECT count(*) FROM rooms.room WHERE status = 'ACTIVE'");
        boolean empty = count("SELECT count(*) FROM rooms.room") == 0 && count("SELECT count(*) FROM rooms.room_type") == 0;
        List<TypeStatus> types = jdbc.query("""
                SELECT t.id, t.code, t.name, t.planned_rooms,
                       (SELECT count(*) FROM rooms.room r WHERE r.room_type_id = t.id AND r.status = 'ACTIVE') AS active
                FROM rooms.room_type t WHERE t.status = 'ACTIVE' ORDER BY t.sort, t.name""",
                (rs, i) -> new TypeStatus(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getInt("active"), (Integer) rs.getObject("planned_rooms")));
        return new SetupStatus(empty, rooms, types);
    }

    @Transactional(readOnly = true)
    public List<RoomView> list() {
        return views("", List.of());
    }

    // ---------------------------------------------------------------- the guided setup save (D-463)

    public SetupResult setup(Actor actor, UUID key, SetupRequest req) {
        return idempotency.run(actor, key, req, SetupResult.class, () -> saveSetup(actor, req));
    }

    private SetupResult saveSetup(Actor actor, SetupRequest req) {
        lockNumbers();
        if (count("SELECT count(*) FROM rooms.room") > 0 || count("SELECT count(*) FROM rooms.room_type") > 0)
            throw new ApiException(HttpStatus.CONFLICT, "SETUP_DONE", "Rooms are already set up. Add rooms from the Rooms page.");

        List<NamedIn> categories = orEmpty(req.categories());
        List<TypeIn> types = orEmpty(req.types());
        List<NamedIn> zones = orEmpty(req.zones());
        List<NamedIn> features = orEmpty(req.features());
        List<RoomIn> rooms = orEmpty(req.rooms());

        Map<String, String> fields = new LinkedHashMap<>();
        Set<String> categoryRefs = named(fields, "categories", categories);
        Set<String> zoneRefs = named(fields, "zones", zones);
        Set<String> featureRefs = named(fields, "features", features);
        Set<String> typeRefs = new HashSet<>();
        Set<String> typeCodes = new HashSet<>();
        if (types.isEmpty()) fields.put("types", "REQUIRED");
        for (int i = 0; i < types.size(); i++) {
            TypeIn t = types.get(i);
            String p = "types[" + i + "].";
            ref(fields, p + "ref", t.ref(), typeRefs);
            Checks.name(fields, p + "name", t.name());
            if (t.name() != null && !t.name().isBlank() && !typeCodes.add(Checks.code(t.name()))) fields.put(p + "name", "DUPLICATE");
            if (t.categoryRef() == null || !categoryRefs.contains(t.categoryRef())) fields.put(p + "categoryRef", "UNKNOWN");
            Checks.maxLength(fields, p + "bedConfig", t.bedConfig(), 80);
            Checks.occupancy(fields, p, t.baseOccupancy(), t.maxAdults(), t.maxChildren(), t.maxOccupancy(), t.plannedRooms());
        }
        if (rooms.isEmpty()) fields.put("rooms", "REQUIRED");
        if (rooms.size() > Checks.MAX_SETUP_ROOMS) fields.put("rooms", "TOO_MANY");
        for (int i = 0; i < rooms.size(); i++) {
            RoomIn r = rooms.get(i);
            String p = "rooms[" + i + "].";
            if (r.number() == null || !Checks.NUMBER.matcher(r.number().strip()).matches()) fields.put(p + "number", "INVALID");
            if (r.typeRef() == null || !typeRefs.contains(r.typeRef())) fields.put(p + "typeRef", "UNKNOWN");
            if (r.zoneRef() == null || !zoneRefs.contains(r.zoneRef())) fields.put(p + "zoneRef", "UNKNOWN");
            Checks.maxLength(fields, p + "floor", r.floor(), 10);
            for (String f : orEmpty(r.featureRefs())) if (!featureRefs.contains(f)) fields.put(p + "featureRefs", "UNKNOWN");
        }
        if (!fields.isEmpty()) throw ApiException.invalid(fields);

        Map<String, String> duplicates = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (RoomIn r : rooms) {
            String n = r.number().strip();
            if (!seen.add(n.toLowerCase(Locale.ROOT))) duplicates.put(n, "DUPLICATE_IN_BATCH");
        }
        if (!duplicates.isEmpty()) throw duplicateNumbers(duplicates);

        Map<String, UUID> categoryIds = insertNamed("room_category", categories);
        Map<String, UUID> zoneIds = insertNamed("room_zone", zones);
        Map<String, UUID> featureIds = insertNamed("room_feature", features);
        Map<String, UUID> typeIds = new HashMap<>();
        for (int i = 0; i < types.size(); i++) {
            TypeIn t = types.get(i);
            UUID id = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO rooms.room_type (id, code, name, category_id, bed_config, base_occupancy, max_adults, max_children,
                                                 max_occupancy, extra_bed_allowed, planned_rooms, sort)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    id, Checks.code(t.name()), t.name().strip(), categoryIds.get(t.categoryRef()), Checks.trim(t.bedConfig()),
                    t.baseOccupancy(), t.maxAdults(), t.maxChildren() == null ? 0 : t.maxChildren(), t.maxOccupancy(),
                    Boolean.TRUE.equals(t.extraBedAllowed()), t.plannedRooms(), i);
            typeIds.put(t.ref(), id);
        }
        for (RoomIn r : rooms) {
            UUID id = insertRoom(actor, r.number().strip(), typeIds.get(r.typeRef()), zoneIds.get(r.zoneRef()), Checks.trim(r.floor()));
            for (String f : new HashSet<>(orEmpty(r.featureRefs()))) link(id, featureIds.get(f));
        }

        SetupResult result = new SetupResult(categories.size(), types.size(), zones.size(), features.size(), rooms.size());
        audit.record(actor, "ROOM_SETUP_COMPLETED", "ROOM_SETUP", null, null, result, null);
        events.changed(typeIds.values());
        publisher.publishEvent(new RoomChanged(null));   // boards reload (2.3-M5)
        return result;
    }

    /** refs unique and present, names present, codes unique within the list. */
    private static Set<String> named(Map<String, String> fields, String list, List<NamedIn> items) {
        Set<String> refs = new HashSet<>();
        Set<String> codes = new HashSet<>();
        if (items.isEmpty() && !list.equals("features")) fields.put(list, "REQUIRED");
        for (int i = 0; i < items.size(); i++) {
            NamedIn n = items.get(i);
            String p = list + "[" + i + "].";
            ref(fields, p + "ref", n.ref(), refs);
            Checks.name(fields, p + "name", n.name());
            if (n.name() != null && !n.name().isBlank() && !codes.add(Checks.code(n.name()))) fields.put(p + "name", "DUPLICATE");
        }
        return refs;
    }

    private static void ref(Map<String, String> fields, String field, String ref, Set<String> refs) {
        if (ref == null || ref.isBlank()) fields.put(field, "REQUIRED");
        else if (!refs.add(ref)) fields.put(field, "DUPLICATE");
    }

    private Map<String, UUID> insertNamed(String table, List<NamedIn> items) {
        Map<String, UUID> ids = new HashMap<>();
        for (int i = 0; i < items.size(); i++) {
            NamedIn n = items.get(i);
            UUID id = UUID.randomUUID();
            jdbc.update("INSERT INTO rooms." + table + " (id, code, name, sort) VALUES (?, ?, ?, ?)",
                    id, Checks.code(n.name()), n.name().strip(), i);
            ids.put(n.ref(), id);
        }
        return ids;
    }

    // ---------------------------------------------------------------- bulk add (plan §3.2)

    /** The preview check: every problem at once, nothing saved (the wizard and the Add rooms dialog show them inline). */
    @Transactional(readOnly = true)
    public DryRun dryRun(BulkRequest req) {
        checkBulk(req);
        List<Problem> problems = problems(req.numbers());
        return new DryRun(problems.isEmpty(), problems);
    }

    public BulkResult bulk(Actor actor, UUID key, BulkRequest req) {
        checkBulk(req);
        return idempotency.run(actor, key, req, BulkResult.class, () -> {
            lockNumbers();
            List<Problem> problems = problems(req.numbers());
            Map<String, String> invalid = new LinkedHashMap<>();
            Map<String, String> duplicates = new LinkedHashMap<>();
            for (Problem p : problems) (p.reason().equals("INVALID") ? invalid : duplicates).put(p.number(), p.reason());
            if (!invalid.isEmpty()) throw ApiException.invalid(invalid);
            if (!duplicates.isEmpty()) throw duplicateNumbers(duplicates);
            List<UUID> features = orEmpty(req.featureIds()).stream().distinct().toList();
            for (String number : req.numbers()) {
                UUID id = insertRoom(actor, number.strip(), req.roomTypeId(), req.zoneId(), Checks.trim(req.floor()));
                for (UUID f : features) link(id, f);
            }
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("roomTypeId", req.roomTypeId());
            after.put("zoneId", req.zoneId());
            after.put("numbers", req.numbers().stream().map(String::strip).toList());
            audit.record(actor, "ROOMS_ADDED", "ROOM_TYPE", req.roomTypeId(), null, after, null);
            events.changed(List.of(req.roomTypeId()));
            publisher.publishEvent(new RoomChanged(null));
            return new BulkResult(req.numbers().size());
        });
    }

    /** Request shape and references (type, zone, features active). Number problems are reported separately. */
    private void checkBulk(BulkRequest req) {
        List<String> numbers = orEmpty(req.numbers());
        if (numbers.size() > Checks.MAX_BULK)
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOO_MANY_ROOMS", "At most " + Checks.MAX_BULK + " rooms can be added at once.");
        Map<String, String> fields = new LinkedHashMap<>();
        if (numbers.isEmpty()) fields.put("numbers", "REQUIRED");
        if (req.roomTypeId() == null || !active("room_type", req.roomTypeId())) fields.put("roomTypeId", "UNKNOWN");
        if (req.zoneId() == null || !active("room_zone", req.zoneId())) fields.put("zoneId", "UNKNOWN");
        for (UUID f : orEmpty(req.featureIds())) if (f == null || !active("room_feature", f)) fields.put("featureIds", "UNKNOWN");
        Checks.maxLength(fields, "floor", req.floor(), 10);
        if (!fields.isEmpty()) throw ApiException.invalid(fields);
    }

    /** Each number once, in the order given: INVALID, DUPLICATE_IN_BATCH (case ignored) or EXISTS (archived rooms too). */
    private List<Problem> problems(List<String> numbers) {
        List<String> valid = numbers.stream().filter(Objects::nonNull).map(String::strip)
                .filter(n -> Checks.NUMBER.matcher(n).matches()).map(n -> n.toLowerCase(Locale.ROOT)).toList();
        Set<String> existing = new HashSet<>(jdbc.queryForList("SELECT lower(number) FROM rooms.room WHERE lower(number) = ANY(?)",
                String.class, (Object) valid.toArray(String[]::new)));
        List<Problem> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String raw : numbers) {
            String n = raw == null ? "" : raw.strip();
            if (!Checks.NUMBER.matcher(n).matches()) out.add(new Problem(raw == null ? "" : raw, "INVALID"));
            else if (!seen.add(n.toLowerCase(Locale.ROOT))) out.add(new Problem(raw, "DUPLICATE_IN_BATCH"));
            else if (existing.contains(n.toLowerCase(Locale.ROOT))) out.add(new Problem(raw, "EXISTS"));
        }
        return out;
    }

    // ---------------------------------------------------------------- edit, archive, restore (plan §3.3)

    @Transactional
    public RoomView update(Actor actor, UUID id, RoomEdit e) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (e.number() == null || !Checks.NUMBER.matcher(e.number().strip()).matches()) fields.put("number", "INVALID");
        if (e.roomTypeId() == null) fields.put("roomTypeId", "REQUIRED");
        if (e.zoneId() == null) fields.put("zoneId", "REQUIRED");
        if (e.version() == null) fields.put("version", "REQUIRED");
        Checks.maxLength(fields, "floor", e.floor(), 10);
        Checks.maxLength(fields, "notes", e.notes(), 500);
        if (!fields.isEmpty()) throw ApiException.invalid(fields);

        lockNumbers();
        Map<String, Object> row = lockRoom(id);
        if (((Number) row.get("version")).intValue() != e.version())
            throw new ApiException(HttpStatus.CONFLICT, "STALE", "Someone else changed this room. Reload and try again.");
        if (!"ACTIVE".equals(row.get("status")))
            throw new ApiException(HttpStatus.CONFLICT, "ARCHIVED", "Restore the room before editing it.");
        UUID oldType = (UUID) row.get("room_type_id");
        Set<UUID> oldFeatures = new HashSet<>(jdbc.queryForList("SELECT feature_id FROM rooms.room_feature_link WHERE room_id = ?", UUID.class, id));
        if (!e.roomTypeId().equals(oldType) && !active("room_type", e.roomTypeId())) fields.put("roomTypeId", "UNKNOWN");
        if (!e.zoneId().equals(row.get("zone_id")) && !active("room_zone", e.zoneId())) fields.put("zoneId", "UNKNOWN");
        List<UUID> features = orEmpty(e.featureIds()).stream().distinct().toList();
        for (UUID f : features) if (f == null || (!oldFeatures.contains(f) && !active("room_feature", f))) fields.put("featureIds", "UNKNOWN");
        if (!fields.isEmpty()) throw ApiException.invalid(fields);
        String number = e.number().strip();
        if (count("SELECT count(*) FROM rooms.room WHERE lower(number) = lower(?) AND id <> ?", number, id) > 0)
            throw duplicateNumbers(Map.of(number, "EXISTS"));

        RoomView before = view(id);
        jdbc.update("""
                UPDATE rooms.room SET number = ?, room_type_id = ?, zone_id = ?, floor = ?, accessible = ?, notes = ?,
                       version = version + 1, updated_by = ?, updated_at = ? WHERE id = ?""",
                number, e.roomTypeId(), e.zoneId(), Checks.trim(e.floor()), Boolean.TRUE.equals(e.accessible()),
                Checks.trim(e.notes()), actor.sub(), now(), id);
        jdbc.update("DELETE FROM rooms.room_feature_link WHERE room_id = ?", id);
        for (UUID f : features) link(id, f);
        RoomView after = view(id);
        audit.record(actor, "ROOM_UPDATED", "ROOM", id, before, after, null);
        if (!e.roomTypeId().equals(oldType)) events.changed(List.of(oldType, e.roomTypeId()));
        publisher.publishEvent(new RoomChanged(id));
        return after;
    }

    @Transactional
    public RoomView archive(Actor actor, UUID id, String reason) {
        String why = requireReason(reason);
        Map<String, Object> row = lockRoom(id);
        if (!"ACTIVE".equals(row.get("status")))
            throw new ApiException(HttpStatus.CONFLICT, "NOT_ACTIVE", "This room is already archived.");
        for (RoomUsageCheck check : usageChecks) {
            check.reasonNotToArchive(id).ifPresent(r -> {
                throw new ApiException(HttpStatus.CONFLICT, "IN_USE", r);
            });
        }
        return setStatus(actor, id, row, "ARCHIVED", "ROOM_ARCHIVED", why);
    }

    @Transactional
    public RoomView restore(Actor actor, UUID id, String reason) {
        String why = requireReason(reason);
        Map<String, Object> row = lockRoom(id);
        if (!"ARCHIVED".equals(row.get("status")))
            throw new ApiException(HttpStatus.CONFLICT, "NOT_ARCHIVED", "This room is not archived.");
        if (!active("room_type", (UUID) row.get("room_type_id")) || !active("room_zone", (UUID) row.get("zone_id")))
            throw new ApiException(HttpStatus.CONFLICT, "PARENT_ARCHIVED", "Restore the room's type and zone first.");
        return setStatus(actor, id, row, "ACTIVE", "ROOM_RESTORED", why);
    }

    private RoomView setStatus(Actor actor, UUID id, Map<String, Object> row, String status, String action, String reason) {
        RoomView before = view(id);
        jdbc.update("UPDATE rooms.room SET status = ?, version = version + 1, updated_by = ?, updated_at = ? WHERE id = ?",
                status, actor.sub(), now(), id);
        RoomView after = view(id);
        audit.record(actor, action, "ROOM", id, Map.of("status", before.status()), Map.of("status", after.status()), reason);
        events.changed(List.of((UUID) row.get("room_type_id")));
        publisher.publishEvent(new RoomChanged(id));   // archived: boards drop the tile
        return after;
    }

    static String requireReason(String reason) {
        if (reason == null || reason.isBlank()) throw ApiException.invalid(Map.of("reason", "REQUIRED"));
        if (reason.strip().length() > 500) throw ApiException.invalid(Map.of("reason", "TOO_LONG"));
        return reason.strip();
    }

    // ---------------------------------------------------------------- helpers

    private Map<String, Object> lockRoom(UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT room_type_id, zone_id, status, version FROM rooms.room WHERE id = ? FOR UPDATE", id);
        if (rows.isEmpty()) throw ApiException.notFound("Room");
        return rows.getFirst();
    }

    private void lockNumbers() {
        jdbc.queryForList("SELECT pg_advisory_xact_lock(?)", NUMBER_LOCK);
    }

    private UUID insertRoom(Actor actor, String number, UUID type, UUID zone, String floor) {
        UUID id = UUID.randomUUID();
        Timestamp now = now();
        jdbc.update("""
                INSERT INTO rooms.room (id, number, room_type_id, zone_id, floor, created_by, created_at, updated_by, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""", id, number, type, zone, floor, actor.sub(), now, actor.sub(), now);
        return id;
    }

    private void link(UUID room, UUID feature) {
        jdbc.update("INSERT INTO rooms.room_feature_link (room_id, feature_id) VALUES (?, ?)", room, feature);
    }

    private boolean active(String table, UUID id) {
        return count("SELECT count(*) FROM rooms." + table + " WHERE id = ? AND status = 'ACTIVE'", id) > 0;
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    private Timestamp now() {
        return Timestamp.from(clock.instant());
    }

    static boolean inspectionRequired(JdbcTemplate jdbc) {
        Boolean on = jdbc.queryForObject("SELECT inspection_required FROM rooms.room_setting WHERE id = 1", Boolean.class);
        return on == null || on;
    }

    RoomView view(UUID id) {
        List<RoomView> v = views("WHERE r.id = ?", List.of(id));
        if (v.isEmpty()) throw ApiException.notFound("Room");
        return v.getFirst();
    }

    /** Rooms as the API shows them, with the status code and the changes the signed-in caller may make. */
    List<RoomView> views(String where, List<Object> args) {
        boolean inspection = inspectionRequired(jdbc);
        Set<String> held = Held.now();
        Map<UUID, List<FeatureRef>> features = new HashMap<>();
        jdbc.query("""
                SELECT l.room_id, f.id, f.code, f.name FROM rooms.room_feature_link l
                JOIN rooms.room_feature f ON f.id = l.feature_id ORDER BY f.sort, f.name""",
                (ResultSet rs) -> {
                    features.computeIfAbsent(rs.getObject("room_id", UUID.class), k -> new ArrayList<>())
                            .add(new FeatureRef(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name")));
                });
        return jdbc.query("""
                SELECT r.id, r.number, r.room_type_id, t.code AS type_code, t.name AS type_name, r.zone_id, z.name AS zone_name,
                       r.floor, r.accessible, r.notes, r.status, r.version, r.occupancy, r.housekeeping, r.service, r.status_version,
                       (SELECT max(b.to_date) FROM rooms.room_block b WHERE b.room_id = r.id AND b.state = 'ACTIVE') AS blocked_until
                FROM rooms.room r JOIN rooms.room_type t ON t.id = r.room_type_id JOIN rooms.room_zone z ON z.id = r.zone_id
                """ + where + " ORDER BY lower(r.number)",
                (rs, i) -> room(rs, features, inspection, held), args.toArray());
    }

    private static RoomView room(ResultSet rs, Map<UUID, List<FeatureRef>> features, boolean inspection, Set<String> held)
            throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        Occupancy occupancy = Occupancy.valueOf(rs.getString("occupancy"));
        Housekeeping housekeeping = Housekeeping.valueOf(rs.getString("housekeeping"));
        Service service = Service.valueOf(rs.getString("service"));
        boolean active = "ACTIVE".equals(rs.getString("status"));
        List<AllowedChange> allowed = !active ? List.of() : StatusRules.allowed(housekeeping, inspection, held).stream()
                .map(c -> new AllowedChange(c.to().name(), c.reasonRequired())).toList();
        return new RoomView(id, rs.getString("number"), rs.getObject("room_type_id", UUID.class), rs.getString("type_code"),
                rs.getString("type_name"), rs.getObject("zone_id", UUID.class), rs.getString("zone_name"), rs.getString("floor"),
                features.getOrDefault(id, List.of()), rs.getBoolean("accessible"), rs.getString("notes"), rs.getString("status"),
                rs.getInt("version"), occupancy.name(), housekeeping.name(), service.name(),
                RoomStatus.derive(occupancy, housekeeping, service, inspection).name(), rs.getInt("status_version"), allowed,
                rs.getObject("blocked_until", java.time.LocalDate.class));
    }

    static ApiException duplicateNumbers(Map<String, String> numbers) {
        return new ApiException(HttpStatus.CONFLICT, "DUPLICATE_NUMBER", "Some room numbers are already used.", numbers);
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}
