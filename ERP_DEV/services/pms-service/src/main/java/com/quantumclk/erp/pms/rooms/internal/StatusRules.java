package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping.CLEAN;
import static com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping.CLEANING;
import static com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping.DIRTY;
import static com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping.INSPECTED;

/**
 * The housekeeping change table (2.3 plan §4.3, 2.3-M3 plan §3.3, D-467) as data: who may move a room from what to
 * what, and whether a reason is needed. Occupancy changes only through {@code RoomsApi} (front office); service changes
 * only through blocks (M4). Anything not here is refused with INVALID_TRANSITION.
 */
final class StatusRules {
    static final String TASKS = "housekeeping.tasks_complete";
    static final String INSPECT = "housekeeping.inspect";
    static final String UPDATE = "rooms.status_update";
    static final String OVERRIDE = "rooms.status_override";

    /** One allowed move. {@code cleaning}: the CleaningRequired reason when the room becomes DIRTY. */
    record Change(Housekeeping to, String permission, boolean reasonRequired, boolean override, String cleaning) {}

    private record Rule(Housekeeping from, Housekeeping to, String permission, boolean reasonRequired, boolean inspectionOnly,
                        String cleaning) {}

    /** In order: when two rules fit, the first one names the change (a failed inspection before a manual "dirty"). */
    private static final List<Rule> RULES = List.of(
            new Rule(DIRTY, CLEANING, TASKS, false, false, null),          // housekeeper starts
            new Rule(CLEANING, CLEAN, TASKS, false, false, null),          // housekeeper finishes
            new Rule(CLEAN, INSPECTED, INSPECT, false, true, null),        // supervisor passes it
            new Rule(CLEAN, DIRTY, INSPECT, true, true, "FAILED_INSPECTION"),
            new Rule(CLEAN, DIRTY, UPDATE, true, false, "MANUAL"),         // room used again, guest complaint
            new Rule(INSPECTED, DIRTY, UPDATE, true, false, "MANUAL"));

    private StatusRules() {}

    /** The change from → to for a caller holding {@code held}; a regular rule wins over the override. */
    static Optional<Change> find(Housekeeping from, Housekeeping to, boolean inspectionRequired, Set<String> held) {
        if (from == to) return Optional.empty();
        for (Rule r : RULES) {
            if (r.from == from && r.to == to && held.contains(r.permission) && (!r.inspectionOnly || inspectionRequired))
                return Optional.of(new Change(to, r.permission, r.reasonRequired, false, r.cleaning));
        }
        if (held.contains(OVERRIDE)) return Optional.of(new Change(to, OVERRIDE, true, true, to == DIRTY ? "MANUAL" : null));
        return Optional.empty();
    }

    /** Every change the caller may make from {@code from}, in the order of the housekeeping cycle. */
    static List<Change> allowed(Housekeeping from, boolean inspectionRequired, Set<String> held) {
        List<Change> out = new ArrayList<>();
        for (Housekeeping to : Housekeeping.values()) find(from, to, inspectionRequired, held).ifPresent(out::add);
        return out;
    }

    /** Every permission the table names (checked against the catalogue in tests). */
    static Set<String> permissions() {
        Set<String> out = new LinkedHashSet<>();
        RULES.forEach(r -> out.add(r.permission));
        out.add(OVERRIDE);
        return out;
    }
}
