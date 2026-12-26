package com.quantumclk.erp.pms.rooms.internal;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Field rules shared by the setup save and the single edits, so the wizard and the Rooms page agree. */
final class Checks {
    private Checks() {}

    /** A room number: letters, digits and dashes, up to 10, e.g. 101, C1, PV-2 (same rule as the V2 CHECK). */
    static final Pattern NUMBER = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9-]{0,9}$");
    static final Pattern CODE = Pattern.compile("^[A-Z][A-Z0-9_]{0,39}$");
    static final int MAX_BULK = 200;
    static final int MAX_SETUP_ROOMS = 500;

    /** "Premium Queen" → PREMIUM_QUEEN; "Café 2" → CAFE_2; a leading digit gets X_. Stable: events carry it. */
    static String code(String name) {
        String s = Normalizer.normalize(name.strip(), Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (s.isEmpty()) s = "X";
        if (!Character.isLetter(s.charAt(0))) s = "X_" + s;
        if (s.length() > 40) s = s.substring(0, 40).replaceAll("_+$", "");
        return s;
    }

    static void name(Map<String, String> fields, String field, String value) {
        if (value == null || value.isBlank()) fields.put(field, "REQUIRED");
        else if (value.strip().length() > 80) fields.put(field, "TOO_LONG");
    }

    static void maxLength(Map<String, String> fields, String field, String value, int max) {
        if (value != null && value.length() > max) fields.put(field, "TOO_LONG");
    }

    static void range(Map<String, String> fields, String field, Integer value, int min, int max, boolean required) {
        if (value == null) {
            if (required) fields.put(field, "REQUIRED");
        } else if (value < min || value > max) fields.put(field, "OUT_OF_RANGE");
    }

    /** Guest numbers of a room type (plan §3.1): max ≥ base and max ≥ adults, all within sane bounds. */
    static void occupancy(Map<String, String> fields, String prefix, Integer base, Integer adults, Integer children,
                          Integer max, Integer planned) {
        range(fields, prefix + "baseOccupancy", base, 1, 20, true);
        range(fields, prefix + "maxAdults", adults, 1, 20, true);
        range(fields, prefix + "maxChildren", children, 0, 20, false);
        range(fields, prefix + "maxOccupancy", max, 1, 40, true);
        range(fields, prefix + "plannedRooms", planned, 0, 999, false);
        if (max != null && !fields.containsKey(prefix + "maxOccupancy")) {
            if (base != null && max < base) fields.put(prefix + "maxOccupancy", "BELOW_BASE_OCCUPANCY");
            else if (adults != null && max < adults) fields.put(prefix + "maxOccupancy", "BELOW_MAX_ADULTS");
        }
    }

    static String trim(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    static String rooms(long n) {
        return n + (n == 1 ? " room" : " rooms");
    }
}
