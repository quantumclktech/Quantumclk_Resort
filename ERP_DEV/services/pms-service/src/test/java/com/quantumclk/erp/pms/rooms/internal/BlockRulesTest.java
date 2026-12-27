package com.quantumclk.erp.pms.rooms.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** Block rules as plain functions (2.3-M4 plan §3.2, §4 test 1; D-472, D-476). */
class BlockRulesTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 26);

    @Test
    void newBlockNeedsAKindAReasonAndDatesFromTodayOn() {
        assertThat(BlockRules.check("OOO", TODAY, TODAY, "MAINTENANCE", null, TODAY)).isEmpty();
        assertThat(BlockRules.check("OOS", TODAY.plusDays(3), TODAY.plusDays(5), "DEEP_CLEAN", null, TODAY)).isEmpty();
        assertThat(BlockRules.check("BROKEN", TODAY, TODAY, "MAINTENANCE", null, TODAY)).containsEntry("kind", "INVALID");
        assertThat(BlockRules.check(null, TODAY, TODAY, "MAINTENANCE", null, TODAY)).containsEntry("kind", "REQUIRED");
        assertThat(BlockRules.check("OOO", TODAY.minusDays(1), TODAY, "MAINTENANCE", null, TODAY)).containsEntry("from", "PAST");
        assertThat(BlockRules.check("OOO", TODAY, null, "MAINTENANCE", null, TODAY)).containsEntry("to", "REQUIRED");   // Q-061 placeholder
        assertThat(BlockRules.check("OOO", null, TODAY, "MAINTENANCE", null, TODAY)).containsEntry("from", "REQUIRED");
        assertThat(BlockRules.check("OOO", TODAY.plusDays(2), TODAY.plusDays(1), "MAINTENANCE", null, TODAY))
                .containsEntry("to", "BEFORE_FROM");
        assertThat(BlockRules.check("OOO", TODAY, TODAY, "HOLIDAY", null, TODAY)).containsEntry("reasonCode", "INVALID");
        assertThat(BlockRules.check("OOO", TODAY, TODAY, null, null, TODAY)).containsEntry("reasonCode", "REQUIRED");
        assertThat(BlockRules.check("OOO", TODAY, TODAY, "OTHER", " ", TODAY)).containsEntry("note", "REQUIRED");
        assertThat(BlockRules.check("OOO", TODAY, TODAY, "OTHER", "wasps' nest", TODAY)).isEmpty();
        assertThat(BlockRules.check("OOO", TODAY, TODAY, "MAINTENANCE", "x".repeat(501), TODAY)).containsEntry("note", "TOO_LONG");
    }

    @Test
    void bothEndsAreIncludedSoTouchingDatesOverlap() {
        LocalDate a = TODAY.plusDays(2), b = TODAY.plusDays(4);
        assertThat(BlockRules.overlaps(a, b, b, b.plusDays(3))).isTrue();          // ends on the day the other starts
        assertThat(BlockRules.overlaps(a, b, a.minusDays(3), a)).isTrue();
        assertThat(BlockRules.overlaps(a, b, a.plusDays(1), a.plusDays(1))).isTrue();   // inside
        assertThat(BlockRules.overlaps(a, b, a.minusDays(1), b.plusDays(1))).isTrue();  // around
        assertThat(BlockRules.overlaps(a, b, b.plusDays(1), b.plusDays(2))).isFalse();  // the day after
        assertThat(BlockRules.overlaps(a, b, a.minusDays(2), a.minusDays(1))).isFalse();
    }

    @Test
    void eachActionHasOneStateItWorksFrom() {
        assertThat(BlockRules.refusal("extend", "SCHEDULED")).isEmpty();
        assertThat(BlockRules.refusal("extend", "ACTIVE")).isEmpty();
        assertThat(BlockRules.refusal("extend", "RELEASED")).contains("NOT_OPEN");
        assertThat(BlockRules.refusal("extend", "CANCELLED")).contains("NOT_OPEN");
        assertThat(BlockRules.refusal("release", "ACTIVE")).isEmpty();
        assertThat(BlockRules.refusal("release", "SCHEDULED")).contains("NOT_ACTIVE");
        assertThat(BlockRules.refusal("release", "RELEASED")).contains("NOT_ACTIVE");
        assertThat(BlockRules.refusal("cancel", "SCHEDULED")).isEmpty();
        assertThat(BlockRules.refusal("cancel", "ACTIVE")).contains("ALREADY_STARTED");
        assertThat(BlockRules.refusal("cancel", "CANCELLED")).contains("NOT_OPEN");
    }

    @Test
    void anExtensionOnlyMovesTheEndLater() {
        assertThat(BlockRules.checkExtend(TODAY.plusDays(3), TODAY.plusDays(4))).isEmpty();
        assertThat(BlockRules.checkExtend(TODAY.plusDays(3), TODAY.plusDays(3))).isEqualTo(Map.of("to", "NOT_LATER"));
        assertThat(BlockRules.checkExtend(TODAY.plusDays(3), TODAY.plusDays(1))).isEqualTo(Map.of("to", "NOT_LATER"));
        assertThat(BlockRules.checkExtend(TODAY.plusDays(3), null)).isEqualTo(Map.of("to", "REQUIRED"));
    }

    @Test
    void theJobStartsBlocksOnTheirFirstDayAndEndsThemAfterTheLast() {
        assertThat(BlockRules.dueToStart("SCHEDULED", TODAY, TODAY)).isTrue();
        assertThat(BlockRules.dueToStart("SCHEDULED", TODAY.minusDays(2), TODAY)).isTrue();   // the job was down: catch up
        assertThat(BlockRules.dueToStart("SCHEDULED", TODAY.plusDays(1), TODAY)).isFalse();
        assertThat(BlockRules.dueToStart("ACTIVE", TODAY, TODAY)).isFalse();
        assertThat(BlockRules.dueToEnd("ACTIVE", TODAY, TODAY)).isFalse();                   // the last day is still blocked
        assertThat(BlockRules.dueToEnd("ACTIVE", TODAY.minusDays(1), TODAY)).isTrue();
        assertThat(BlockRules.dueToEnd("SCHEDULED", TODAY.minusDays(1), TODAY)).isFalse();
    }
}
