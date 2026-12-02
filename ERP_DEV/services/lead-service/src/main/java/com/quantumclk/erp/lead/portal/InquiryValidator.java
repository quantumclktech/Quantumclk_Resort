package com.quantumclk.erp.lead.portal;

import com.quantumclk.erp.lead.LeadType;
import com.quantumclk.erp.lead.portal.PortalDtos.InquiryRequest;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Checks a website inquiry and returns it cleaned up (trimmed, blanks → null). Required fields depend on the type
 * (D-207). The same rules are enforced again by CHECK constraints in V2__inquiry_intake.sql.
 */
final class InquiryValidator {

    static final int MAX_NOTES = 2000;
    static final int MAX_STAY_GUESTS = 100;
    static final int MAX_EVENT_HEADCOUNT = 2000;
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern PHONE_CHARS = Pattern.compile("^[0-9+()\\-. ]+$");

    /** A checked inquiry. Stay fields are null for MEMBERSHIP and GENERAL (they are ignored there). */
    record Valid(LeadType type, String name, String email, String phone, LocalDate checkinDate, LocalDate checkoutDate,
                 String roomCategory, Integer guestCount, String eventType, String notes) {

        /** Digits of the phone number, for the duplicate check. */
        String phoneDigits() {
            return phone.replaceAll("[^0-9]", "");
        }
    }

    private InquiryValidator() { }

    /**
     * @param today the resort's date (Asia/Kolkata), so "check-in in the past" is judged by the resort's calendar
     * @throws InquiryValidationException with every wrong field
     */
    static Valid check(InquiryRequest r, LocalDate today) {
        Map<String, String> errors = new LinkedHashMap<>();

        LeadType type = LeadType.STAY;
        if (clean(r.type()) != null) {
            try {
                type = LeadType.valueOf(r.type().trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                errors.put("type", "Choose STAY, GROUP_EVENT, MEMBERSHIP or GENERAL.");
            }
        }

        String name = clean(r.name());
        if (name == null || name.length() < 2 || name.length() > 100) {
            errors.put("name", "Enter your name (2 to 100 characters).");
        }
        String email = clean(r.email());
        if (email == null || email.length() > 150 || !EMAIL.matcher(email).matches()) {
            errors.put("email", "Enter a valid email address.");
        }
        String phone = clean(r.phone());
        int digits = phone == null ? 0 : phone.replaceAll("[^0-9]", "").length();
        if (phone == null || phone.length() > 30 || !PHONE_CHARS.matcher(phone).matches() || digits < 7 || digits > 15) {
            errors.put("phone", "Enter a valid phone number.");
        }
        String notes = clean(r.notes());
        if (notes != null && notes.length() > MAX_NOTES) {
            errors.put("notes", "Please keep the message under " + MAX_NOTES + " characters.");
        }
        if (!Boolean.TRUE.equals(r.consent())) {
            errors.put("consent", "Please agree so we can contact you about this inquiry.");
        }

        LocalDate checkin = null;
        LocalDate checkout = null;
        String room = null;
        Integer guests = null;
        String eventType = null;

        switch (type) {
            case STAY -> {
                checkin = date(r.checkinDate(), "checkinDate", "Choose a check-in date.", errors);
                checkout = date(r.checkoutDate(), "checkoutDate", "Choose a check-out date.", errors);
                if (checkin != null && checkin.isBefore(today)) {
                    errors.put("checkinDate", "Check-in cannot be in the past.");
                }
                if (checkin != null && checkout != null && !checkout.isAfter(checkin)) {
                    errors.put("checkoutDate", "Check-out must be at least one night after check-in.");
                }
                room = clean(r.roomCategory());
                if (room == null || room.length() > 100) {
                    errors.put("roomCategory", "Choose a room type.");
                }
                guests = r.guestCount();
                if (guests == null || guests < 1 || guests > MAX_STAY_GUESTS) {
                    errors.put("guestCount", "Enter the number of guests (1 to " + MAX_STAY_GUESTS + ").");
                }
            }
            case GROUP_EVENT -> {
                checkin = date(r.checkinDate(), "checkinDate", "Choose the event date.", errors);
                if (checkin != null && checkin.isBefore(today)) {
                    errors.put("checkinDate", "The event date cannot be in the past.");
                }
                if (clean(r.checkoutDate()) != null) {
                    checkout = date(r.checkoutDate(), "checkoutDate", "Choose a valid end date.", errors);
                    if (checkin != null && checkout != null && checkout.isBefore(checkin)) {
                        errors.put("checkoutDate", "The end date cannot be before the start date.");
                    }
                }
                guests = r.guestCount();
                if (guests == null || guests < 1 || guests > MAX_EVENT_HEADCOUNT) {
                    errors.put("guestCount", "Enter the expected headcount.");
                }
                eventType = clean(r.eventType());
                if (eventType == null || eventType.length() > 60) {
                    errors.put("eventType", "Tell us what kind of event it is.");
                }
            }
            case MEMBERSHIP -> { }
            case GENERAL -> {
                if (notes == null) {
                    errors.put("notes", "Please write your question.");
                }
            }
        }

        if (!errors.isEmpty()) {
            throw new InquiryValidationException(errors);
        }
        return new Valid(type, name, email, phone, checkin, checkout, room, guests, eventType, notes);
    }

    private static LocalDate date(String value, String field, String missing, Map<String, String> errors) {
        String v = clean(value);
        if (v == null) {
            errors.put(field, missing);
            return null;
        }
        try {
            return LocalDate.parse(v);
        } catch (DateTimeParseException e) {
            errors.put(field, "Use the date format yyyy-mm-dd.");
            return null;
        }
    }

    static String clean(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
