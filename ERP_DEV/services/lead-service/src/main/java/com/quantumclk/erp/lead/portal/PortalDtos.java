package com.quantumclk.erp.lead.portal;

import com.quantumclk.erp.lead.Lead;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Website inquiry API shapes (POST /api/v1/portal/inquiries, GET …/me). */
public final class PortalDtos {

    private PortalDtos() { }

    /**
     * What a website form sends. Everything is optional at the JSON level and checked by {@link InquiryValidator}, so
     * the guest gets one 400 with every wrong field instead of the first parse error. Dates are ISO strings (yyyy-MM-dd).
     *
     * @param type    STAY (default, for older clients), GROUP_EVENT, MEMBERSHIP or GENERAL
     * @param consent must be true: the guest ticked the consent line
     * @param website honeypot: hidden on the form, so only bots fill it (D-208)
     */
    public record InquiryRequest(
            String type,
            String name,
            String email,
            String phone,
            String checkinDate,
            String checkoutDate,
            String roomCategory,
            Integer guestCount,
            String eventType,
            String notes,
            Boolean consent,
            String website) { }

    /**
     * Reply to a submission: the reference plus <b>what the guest just sent</b>, never the stored lead. On a repeat
     * within 24 h the reference is the existing lead's, but its stored details stay private (anyone can type
     * anyone's email address).
     */
    public record InquiryReceipt(
            String publicReference,
            String type,
            String status,
            String name,
            String email,
            String phone,
            LocalDate checkinDate,
            LocalDate checkoutDate,
            String roomCategory,
            Integer guestCount,
            String eventType,
            String notes,
            OffsetDateTime createdAt) { }

    /** One of the signed-in guest's own inquiries. No staff names: usernames are internal (L1 adds a first name). */
    public record MyInquiry(
            UUID id,
            String publicReference,
            String type,
            String status,
            LocalDate checkinDate,
            LocalDate checkoutDate,
            String roomCategory,
            Integer guestCount,
            String eventType,
            String notes,
            OffsetDateTime createdAt) {

        static MyInquiry of(Lead l) {
            return new MyInquiry(l.getId(), l.getPublicReference(), l.getType().name(), l.getStatus().name(),
                    l.getCheckinDate(), l.getCheckoutDate(), l.getRoomCategory(), l.getGuestCount(), l.getEventType(),
                    l.getNotes(), l.getCreatedAt());
        }
    }
}
