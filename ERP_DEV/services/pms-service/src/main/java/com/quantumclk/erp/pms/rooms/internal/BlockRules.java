package com.quantumclk.erp.pms.rooms.internal;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Room block rules as plain functions (2.3-M4 plan §3.2, D-472): what a new block needs, when two blocks overlap (both
 * ends included), which state each action works from, and when the job starts and ends a block.
 */
final class BlockRules {
    static final Set<String> KINDS = Set.of("OOO", "OOS");
    static final Set<String> REASONS = Set.of("MAINTENANCE", "DEEP_CLEAN", "RENOVATION", "OWNER_USE", "OTHER");
    static final Set<String> OPEN = Set.of("SCHEDULED", "ACTIVE");

    private BlockRules() {
    }

    /** Field problems of a new block; empty when it may be made. The end date is required (Q-061 placeholder). */
    static Map<String, String> check(String kind, LocalDate from, LocalDate to, String reasonCode, String note, LocalDate today) {
        Map<String, String> f = new LinkedHashMap<>();
        if (kind == null) f.put("kind", "REQUIRED");
        else if (!KINDS.contains(kind)) f.put("kind", "INVALID");
        if (from == null) f.put("from", "REQUIRED");
        else if (from.isBefore(today)) f.put("from", "PAST");
        if (to == null) f.put("to", "REQUIRED");
        else if (from != null && to.isBefore(from)) f.put("to", "BEFORE_FROM");
        if (reasonCode == null) f.put("reasonCode", "REQUIRED");
        else if (!REASONS.contains(reasonCode)) f.put("reasonCode", "INVALID");
        if (note != null && note.length() > 500) f.put("note", "TOO_LONG");
        else if ("OTHER".equals(reasonCode) && (note == null || note.isBlank())) f.put("note", "REQUIRED");
        return f;
    }

    /** Both ends are included, so a block ending on the day another starts overlaps it. */
    static boolean overlaps(LocalDate aFrom, LocalDate aTo, LocalDate bFrom, LocalDate bTo) {
        return !aTo.isBefore(bFrom) && !bTo.isBefore(aFrom);
    }

    /** Why {@code action} (extend, release, cancel) can't run on a block in {@code state}; empty if it can. */
    static Optional<String> refusal(String action, String state) {
        return switch (action) {
            case "extend" -> OPEN.contains(state) ? Optional.empty() : Optional.of("NOT_OPEN");
            case "release" -> "ACTIVE".equals(state) ? Optional.empty() : Optional.of("NOT_ACTIVE");
            case "cancel" -> "SCHEDULED".equals(state) ? Optional.empty()
                    : "ACTIVE".equals(state) ? Optional.of("ALREADY_STARTED") : Optional.of("NOT_OPEN");
            default -> throw new IllegalArgumentException(action);
        };
    }

    /** An extension only moves the last day later; to shorten a running block, release it. */
    static Map<String, String> checkExtend(LocalDate oldTo, LocalDate newTo) {
        if (newTo == null) return Map.of("to", "REQUIRED");
        return newTo.isAfter(oldTo) ? Map.of() : Map.of("to", "NOT_LATER");
    }

    /** The job starts a planned block on its first day, or later if it was down (catch-up). */
    static boolean dueToStart(String state, LocalDate from, LocalDate today) {
        return "SCHEDULED".equals(state) && !from.isAfter(today);
    }

    /** The job ends a running block the day after its last day. */
    static boolean dueToEnd(String state, LocalDate to, LocalDate today) {
        return "ACTIVE".equals(state) && to.isBefore(today);
    }
}
