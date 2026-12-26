package com.quantumclk.erp.pms.rooms.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping;
import com.quantumclk.erp.security.PermissionCatalog;

/**
 * The change table (2.3-M3 plan §3.3, D-467): every from × to × permission × inspection mode, allowed or refused,
 * against a spec written out here independently of {@link StatusRules}.
 */
class StatusRulesTest {
    static final String TASKS = "housekeeping.tasks_complete", INSPECT = "housekeeping.inspect", UPDATE = "rooms.status_update",
            OVERRIDE = "rooms.status_override";

    /** What the plan allows one permission to do on its own. */
    static boolean spec(String perm, Housekeeping from, Housekeeping to, boolean inspection) {
        if (from == to) return false;
        String move = from + ">" + to;
        return switch (perm) {
            case TASKS -> move.equals("DIRTY>CLEANING") || move.equals("CLEANING>CLEAN");
            case INSPECT -> inspection && (move.equals("CLEAN>INSPECTED") || move.equals("CLEAN>DIRTY"));
            case UPDATE -> move.equals("CLEAN>DIRTY") || move.equals("INSPECTED>DIRTY");
            case OVERRIDE -> true;
            default -> false;
        };
    }

    static boolean reasonSpec(String perm, Housekeeping from, Housekeeping to) {
        return perm.equals(OVERRIDE) || to == Housekeeping.DIRTY;
    }

    @Test
    void everyPairForEveryPermission() {
        int checked = 0;
        for (String perm : new String[] {TASKS, INSPECT, UPDATE, OVERRIDE, "rooms.read"})
            for (Housekeeping from : Housekeeping.values())
                for (Housekeeping to : Housekeeping.values())
                    for (boolean inspection : new boolean[] {true, false}) {
                        var rule = StatusRules.find(from, to, inspection, Set.of(perm));
                        String what = perm + " " + from + ">" + to + " inspection=" + inspection;
                        assertThat(rule.isPresent()).as(what).isEqualTo(spec(perm, from, to, inspection));
                        rule.ifPresent(r -> {
                            assertThat(r.reasonRequired()).as(what + " reason").isEqualTo(reasonSpec(perm, from, to));
                            assertThat(r.override()).as(what + " override").isEqualTo(perm.equals(OVERRIDE));
                        });
                        checked++;
                    }
        assertThat(checked).isEqualTo(160);
    }

    @Test
    void aRegularRuleWinsOverTheOverride() {
        var r = StatusRules.find(Housekeeping.DIRTY, Housekeeping.CLEANING, true, Set.of(TASKS, OVERRIDE)).orElseThrow();
        assertThat(r.override()).isFalse();
        assertThat(r.reasonRequired()).isFalse();
    }

    @Test
    void failingAnInspectionIsCalledThat() {
        assertThat(StatusRules.find(Housekeeping.CLEAN, Housekeeping.DIRTY, true, Set.of(INSPECT)).orElseThrow().cleaning())
                .isEqualTo("FAILED_INSPECTION");
        assertThat(StatusRules.find(Housekeeping.INSPECTED, Housekeeping.DIRTY, true, Set.of(UPDATE)).orElseThrow().cleaning())
                .isEqualTo("MANUAL");
    }

    @Test
    void allowedListsWhatTheCallerMayDo() {
        assertThat(StatusRules.allowed(Housekeeping.DIRTY, true, Set.of(TASKS))).extracting(StatusRules.Change::to)
                .containsExactly(Housekeeping.CLEANING);
        assertThat(StatusRules.allowed(Housekeeping.CLEAN, true, Set.of("rooms.read"))).isEmpty();
        assertThat(StatusRules.allowed(Housekeeping.DIRTY, true, Set.of(OVERRIDE))).extracting(StatusRules.Change::to)
                .containsExactly(Housekeeping.CLEANING, Housekeeping.CLEAN, Housekeeping.INSPECTED);
    }

    @Test
    void theTableNamesOnlyCataloguePermissions() {
        PermissionCatalog catalog = PermissionCatalog.load();
        for (String p : StatusRules.permissions()) assertThat(catalog.find(p)).as(p).isPresent();
        assertThat(StatusRules.permissions()).containsExactlyInAnyOrder(TASKS, INSPECT, UPDATE, OVERRIDE);
    }
}
