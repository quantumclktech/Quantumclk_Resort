package com.quantumclk.erp.lead.portal;

import com.quantumclk.erp.lead.Lead;
import com.quantumclk.erp.lead.LeadRepository;
import com.quantumclk.erp.lead.LeadSource;
import com.quantumclk.erp.lead.LeadStatus;
import com.quantumclk.erp.lead.portal.PortalDtos.InquiryReceipt;
import com.quantumclk.erp.lead.portal.PortalDtos.InquiryRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Website inquiry intake (SOW ERP-01 "Inquiry and contact forms", ERP-04 leads; 2.6a-L0).
 * <ol>
 *   <li>honeypot filled → pretend success, store nothing (D-208)</li>
 *   <li>validate per type (D-207)</li>
 *   <li>same email or phone with an open lead in the last 24 h → add a DUPLICATE_SUBMISSION activity to that lead
 *       and return its reference (D-208)</li>
 *   <li>else a new NEW lead with the next gap-free reference GHR-L-000123</li>
 *   <li>consent row; after commit the guest gets the acknowledgement email ({@link InquiryAcknowledgement})</li>
 * </ol>
 * Rate limiting is done before this, at the gateway (InquiryRateLimitFilter).
 */
@Service
public class InquiryService {

    static final String SERIES = "GHR-L";
    private static final Logger log = LoggerFactory.getLogger(InquiryService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final LeadRepository leads;
    private final JdbcClient jdbc;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final String noticeVersion;
    private final Duration duplicateWindow;

    public InquiryService(LeadRepository leads, JdbcClient jdbc, ApplicationEventPublisher events, Clock clock,
                          @Value("${erp.leads.consent-notice-version}") String noticeVersion,
                          @Value("${erp.leads.duplicate-window:PT24H}") Duration duplicateWindow) {
        this.leads = leads;
        this.jdbc = jdbc;
        this.events = events;
        this.clock = clock;
        this.noticeVersion = noticeVersion;
        this.duplicateWindow = duplicateWindow;
    }

    /** Event published inside the transaction; the email goes out only after commit. */
    public record InquiryReceived(UUID leadId, String reference, String name, String email, InquiryValidator.Valid inquiry) { }

    /**
     * @param guestAccountId the gh-guests token subject when the guest is signed in, else null
     */
    @Transactional
    public InquiryReceipt submit(InquiryRequest request, String guestAccountId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (InquiryValidator.clean(request.website()) != null) {
            // A bot filled the hidden field: answer like a real submission so it learns nothing.
            log.info("Inquiry dropped: honeypot filled");
            return new InquiryReceipt(String.format("%s-%06d", SERIES, 1 + RANDOM.nextInt(999_999)),
                    request.type() == null ? "STAY" : request.type(), LeadStatus.NEW.name(), request.name(), request.email(),
                    request.phone(), null, null, request.roomCategory(), request.guestCount(), request.eventType(),
                    request.notes(), now);
        }
        InquiryValidator.Valid v = InquiryValidator.check(request, LocalDate.now(clock));

        lockGuest(v);
        Optional<Existing> open = findOpenDuplicate(v, now);
        if (open.isPresent()) {
            Existing e = open.get();
            jdbc.sql("""
                    INSERT INTO lead_activity (id, lead_id, kind, body, created_by, created_at)
                    VALUES (:id, :lead, 'DUPLICATE_SUBMISSION', :body, 'website', :at)""")
                    .param("id", UUID.randomUUID()).param("lead", e.id()).param("body", summary(v, guestAccountId))
                    .param("at", now).update();
            recordConsent(e.id(), now);
            // Not linked to the signed-in account: someone who only knows the email address must not take over the lead.
            log.info("Inquiry joined open lead {} (repeat within {})", e.reference(), duplicateWindow);
            return receipt(e.reference(), v, now);
        }

        Lead lead = new Lead();
        lead.setId(UUID.randomUUID());
        lead.setPublicReference(nextReference());
        lead.setType(v.type());
        lead.setSource(LeadSource.WEBSITE);
        lead.setName(v.name());
        lead.setEmail(v.email());
        lead.setPhone(v.phone());
        lead.setCheckinDate(v.checkinDate());
        lead.setCheckoutDate(v.checkoutDate());
        lead.setRoomCategory(v.roomCategory());
        lead.setGuestCount(v.guestCount());
        lead.setEventType(v.eventType());
        lead.setNotes(v.notes());
        lead.setStatus(LeadStatus.NEW);
        lead.setGuestAccountId(guestAccountId);
        lead.setCreatedAt(now);
        lead.setUpdatedAt(now);
        leads.saveAndFlush(lead);
        recordConsent(lead.getId(), now);

        events.publishEvent(new InquiryReceived(lead.getId(), lead.getPublicReference(), v.name(), v.email(), v));
        log.info("Inquiry {} received (type {}, signed in: {})", lead.getPublicReference(), v.type(), guestAccountId != null);
        return receipt(lead.getPublicReference(), v, now);
    }

    private record Existing(UUID id, String reference) { }

    /**
     * Serialises submissions of the same guest (email and phone) so two quick clicks become one lead, not two.
     * Transaction-scoped advisory locks, taken in a fixed order so two guests never deadlock.
     */
    private void lockGuest(InquiryValidator.Valid v) {
        long a = jdbc.sql("SELECT hashtextextended(:k, 0)").param("k", "email:" + v.email().toLowerCase()).query(Long.class).single();
        long b = jdbc.sql("SELECT hashtextextended(:k, 0)").param("k", "phone:" + last10(v.phoneDigits())).query(Long.class).single();
        jdbc.sql("SELECT pg_advisory_xact_lock(:k)").param("k", Math.min(a, b)).query(Object.class).single();
        if (a != b) {
            jdbc.sql("SELECT pg_advisory_xact_lock(:k)").param("k", Math.max(a, b)).query(Object.class).single();
        }
    }

    /** Open = NEW or IN_PROGRESS. Same guest = same email (any case) or the same last 10 phone digits. */
    private Optional<Existing> findOpenDuplicate(InquiryValidator.Valid v, OffsetDateTime now) {
        return jdbc.sql("""
                SELECT id, public_reference FROM lead
                 WHERE status IN ('NEW', 'IN_PROGRESS') AND created_at > :since
                   AND (lower(email) = lower(:email) OR right(phone_digits, 10) = :phone)
                 ORDER BY created_at DESC LIMIT 1""")
                .param("since", now.minus(duplicateWindow)).param("email", v.email()).param("phone", last10(v.phoneDigits()))
                .query((rs, i) -> new Existing(rs.getObject(1, UUID.class), rs.getString(2)))
                .optional();
    }

    /** Next number in the same transaction: the counter row lock orders parallel inserts, a rollback returns it. */
    private String nextReference() {
        long n = jdbc.sql("UPDATE lead_counter SET next_number = next_number + 1 WHERE series = :s RETURNING next_number - 1")
                .param("s", SERIES).query(Long.class).single();
        return String.format("%s-%06d", SERIES, n);
    }

    private void recordConsent(UUID leadId, OffsetDateTime at) {
        jdbc.sql("""
                INSERT INTO lead_consent (id, lead_id, notice_version, method, consented_at)
                VALUES (:id, :lead, :v, 'WEB', :at)""")
                .param("id", UUID.randomUUID()).param("lead", leadId).param("v", noticeVersion).param("at", at).update();
    }

    private static InquiryReceipt receipt(String reference, InquiryValidator.Valid v, OffsetDateTime at) {
        return new InquiryReceipt(reference, v.type().name(), LeadStatus.NEW.name(), v.name(), v.email(), v.phone(),
                v.checkinDate(), v.checkoutDate(), v.roomCategory(), v.guestCount(), v.eventType(), v.notes(), at);
    }

    /** What the repeat submission said, for the sales desk's timeline. */
    private static String summary(InquiryValidator.Valid v, String guestAccountId) {
        StringBuilder s = new StringBuilder("Repeat website inquiry (").append(v.type()).append(") from ")
                .append(v.name()).append(", ").append(v.email()).append(", ").append(v.phone());
        if (v.checkinDate() != null) {
            s.append(". Dates: ").append(v.checkinDate()).append(v.checkoutDate() != null ? " to " + v.checkoutDate() : "");
        }
        if (v.roomCategory() != null) s.append(". Room: ").append(v.roomCategory());
        if (v.guestCount() != null) s.append(". Guests: ").append(v.guestCount());
        if (v.eventType() != null) s.append(". Event: ").append(v.eventType());
        if (v.notes() != null) s.append(". Message: ").append(v.notes());
        if (guestAccountId != null) s.append(". Sent while signed in.");
        return s.toString();
    }

    private static String last10(String digits) {
        return digits.length() > 10 ? digits.substring(digits.length() - 10) : digits;
    }
}
