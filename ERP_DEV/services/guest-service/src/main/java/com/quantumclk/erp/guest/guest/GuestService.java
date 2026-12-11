package com.quantumclk.erp.guest.guest;

import com.quantumclk.erp.guest.identity.GuestIdentity;
import com.quantumclk.erp.guest.identity.GuestIdentity.Member;
import com.quantumclk.erp.guest.web.ApiException;
import com.quantumclk.erp.guest.web.CorrelationIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Member and guest accounts on Auth0 (2.0-I6a; D-120, D-378…D-380). Called by access-service when a Loyalty
 * Membership is verified: find or create the member's account in the WhatsApp-code connection by mobile number, keep
 * our guest_id / email / Member ID on it, then send the welcome email (D-379).
 *
 * <p>Repeatable: provisioning the same mobile twice reuses the same account and guest_id and sends the email again.
 * Our own id (guest_id, a UUID) never changes; the Auth0 user id is stored next to it as idp_subject (D-378).
 */
@Service
public class GuestService {

    private static final Logger log = LoggerFactory.getLogger(GuestService.class);
    static final String E164 = "^\\+[1-9][0-9]{7,14}$";

    public record Provision(String email, String firstName, String lastName, String mobile, String membershipId,
                            String validUntil, String requestedBy) { }

    /** welcomeSent=false means the account is ready but the email failed; the caller can resend later. */
    public record Result(UUID guestUserId, boolean welcomeSent, String message) { }

    /** What the website's token says about the signed-in person (claims set by the guest-login Action). */
    public record Caller(String subject, UUID guestIdClaim, String sid, String client, String email, Boolean emailVerified,
                         String phone, String firstName, String lastName) { }

    private final GuestIdentity identity;
    private final WelcomeMailer mailer;
    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    GuestService(GuestIdentity identity, WelcomeMailer mailer, JdbcTemplate jdbc, JsonMapper json) {
        this.identity = identity;
        this.mailer = mailer;
        this.jdbc = jdbc;
        this.json = json;
    }

    /** "+91 98765 43210" → "+919876543210"; anything that isn't a full international number → 400. */
    static String mobile(String raw) {
        String m = raw == null ? "" : raw.replaceAll("[\\s()-]", "");
        if (!m.matches(E164)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "The mobile number must include the country code, e.g. +91 98765 43210.");
        }
        return m;
    }

    public Result provision(Provision p, String caller) {
        String email = p.email().strip().toLowerCase(Locale.ROOT);
        String mobile = mobile(p.mobile());
        String subject;
        UUID guestId;
        try {
            var account = identity.findByPhone(mobile).orElse(null);
            guestId = guestIdFor(account, email);
            Member member = new Member(mobile, email, p.firstName().strip(), p.lastName().strip(), guestId, p.membershipId());
            if (account == null) {
                subject = identity.create(member);
            } else {
                subject = account.subject();
                identity.update(subject, member);   // an existing guest (WhatsApp sign-up) becomes a member
            }
        } catch (GuestIdentity.Unavailable e) {
            audit(caller, p.requestedBy(), "GUEST_PROVISIONING_DEFERRED", null, Map.of("membershipId", p.membershipId()), "identity system unavailable", false);
            throw unavailable();
        }
        upsert(guestId, subject, email, mobile, p);
        audit(caller, p.requestedBy(), "GUEST_PROVISIONED", guestId, Map.of("membershipId", p.membershipId()), null, true);
        return send(guestId, p.validUntil(), caller, p.requestedBy());
    }

    /**
     * Our id for this person, in this order: the row already holding this Auth0 account; the guest_id stored on the
     * Auth0 account; a row with this email (a Keycloak-era member, or a Google guest who is linked to this member at
     * their next Google sign-in, D-164); otherwise a new one.
     */
    private UUID guestIdFor(GuestIdentity.Account account, String email) {
        if (account != null) {
            List<UUID> bySubject = jdbc.queryForList("SELECT guest_id FROM guest_account WHERE idp_subject = ?", UUID.class, account.subject());
            if (!bySubject.isEmpty()) return bySubject.getFirst();
            if (account.guestId() != null) return account.guestId();
        }
        List<UUID> byEmail = jdbc.queryForList("SELECT guest_id FROM guest_account WHERE email = ?", UUID.class, email);
        return byEmail.isEmpty() ? UUID.randomUUID() : byEmail.getFirst();
    }

    public Result resend(UUID guestId, String validUntil, String caller, String requestedBy) {
        Integer known = jdbc.queryForObject("SELECT count(*) FROM guest_account WHERE guest_id = ?", Integer.class, guestId);
        if (known == null || known == 0) throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Unknown guest account.");
        return send(guestId, validUntil, caller, requestedBy);
    }

    private Result send(UUID guestId, String validUntil, String caller, String requestedBy) {
        Map<String, Object> row = jdbc.queryForMap("SELECT email, first_name, membership_id, mobile_e164 FROM guest_account WHERE guest_id = ?", guestId);
        if (row.get("email") == null || row.get("membership_id") == null || row.get("mobile_e164") == null) {
            audit(caller, requestedBy, "GUEST_WELCOME_FAILED", guestId, null, "not a member account", false);
            return new Result(guestId, false, "This account has no membership to welcome.");
        }
        try {
            mailer.send((String) row.get("email"), (String) row.get("first_name"), (String) row.get("membership_id"), validUntil,
                    (String) row.get("mobile_e164"));
        } catch (WelcomeMailer.Failed e) {
            log.warn("Welcome email for guest {} failed", guestId);
            audit(caller, requestedBy, "GUEST_WELCOME_FAILED", guestId, null, "email", false);
            return new Result(guestId, false, "The account is ready, but the welcome email could not be sent. Try Resend welcome.");
        }
        jdbc.update("UPDATE guest_account SET welcome_sent_at = ?, welcome_count = welcome_count + 1, updated_at = ? WHERE guest_id = ?",
                Timestamp.from(Instant.now()), Timestamp.from(Instant.now()), guestId);
        audit(caller, requestedBy, "GUEST_WELCOME_SENT", guestId, null, null, true);
        return new Result(guestId, true, "Welcome email sent.");
    }

    private void upsert(UUID id, String subject, String email, String mobile, Provision p) {
        Timestamp now = Timestamp.from(Instant.now());
        String sql = """
                INSERT INTO guest_account (guest_id, idp_subject, email, first_name, last_name, mobile_e164, membership_id, source, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'MEMBERSHIP', ?, ?)
                ON CONFLICT (guest_id) DO UPDATE SET idp_subject = EXCLUDED.idp_subject, email = COALESCE(EXCLUDED.email, guest_account.email),
                    first_name = EXCLUDED.first_name, last_name = EXCLUDED.last_name, mobile_e164 = EXCLUDED.mobile_e164,
                    membership_id = EXCLUDED.membership_id, updated_at = EXCLUDED.updated_at""";
        try {
            jdbc.update(sql, id, subject, email, p.firstName().strip(), p.lastName().strip(), mobile, p.membershipId(), now, now);
        } catch (DuplicateKeyException e) {
            // The email already belongs to another account row (e.g. a Google guest not yet linked). Keep the member
            // working without it; the Google account joins this member at its next sign-in (D-164).
            log.warn("guest_account email clash while provisioning guest {}", id);
            jdbc.update(sql, id, subject, null, p.firstName().strip(), p.lastName().strip(), mobile, p.membershipId(), now, now);
        }
    }

    /**
     * Profile of the signed-in guest: token claims plus our account record. The landing page calls this after every
     * sign-in or session restore, so it also keeps the account record in guest_db (D-128): the account is found by its
     * Auth0 user id, or on a member's first sign-in by the guest_id claim; a guest who signed up on the website gets a
     * row; each Auth0 session (claim sid) is counted once as a sign-in with an audit entry. A DISABLED account is refused.
     */
    public Map<String, Object> me(Caller c) {
        UUID guestId = record(c);
        List<Map<String, Object>> rows = guestId == null ? List.of()
                : jdbc.queryForList("SELECT email, source, mobile_e164, status FROM guest_account WHERE guest_id = ?", guestId);
        Map<String, Object> row = rows.isEmpty() ? Map.of() : rows.getFirst();
        if ("DISABLED".equals(row.get("status"))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "This account is disabled. Please contact the resort.");
        }
        if (c.sid() != null && !c.sid().isBlank() && !rows.isEmpty()) {
            Timestamp now = Timestamp.from(Instant.now());
            String sid = c.sid().length() > 64 ? c.sid().substring(0, 64) : c.sid();
            // Exactly once per session, also when two pages ask at the same moment (the row lock re-checks the WHERE).
            int counted = jdbc.update("""
                    UPDATE guest_account SET sign_in_count = sign_in_count + 1, first_signed_in_at = COALESCE(first_signed_in_at, ?),
                        last_signed_in_at = ?, last_session_id = ?, updated_at = ?
                    WHERE guest_id = ? AND last_session_id IS DISTINCT FROM ?""", now, now, sid, now, guestId, sid);
            if (counted == 1) audit(c.client() == null ? "guest" : c.client(), null, "GUEST_SIGNED_IN", guestId, null, null, true);
        }
        var out = new LinkedHashMap<String, Object>();
        out.put("guestId", guestId);
        out.put("email", c.email() != null ? c.email() : row.get("email"));
        out.put("firstName", c.firstName());
        out.put("lastName", c.lastName());
        out.put("emailVerified", Boolean.TRUE.equals(c.emailVerified()));
        out.put("mobile", c.phone() != null ? c.phone() : row.get("mobile_e164"));
        out.put("source", row.getOrDefault("source", "SELF_REGISTERED"));
        out.put("status", row.getOrDefault("status", "ACTIVE"));
        return out;
    }

    /** Finds or creates the caller's row and keeps it in step with Auth0; returns its guest_id (null: nothing to store). */
    private UUID record(Caller c) {
        Timestamp now = Timestamp.from(Instant.now());
        String email = c.email() == null || c.email().isBlank() ? null : c.email().strip().toLowerCase(Locale.ROOT);
        String phone = c.phone() != null && c.phone().matches(E164) ? c.phone() : null;
        List<UUID> found = jdbc.queryForList("SELECT guest_id FROM guest_account WHERE idp_subject = ?", UUID.class, c.subject());
        UUID id = found.isEmpty() ? null : found.getFirst();
        if (id == null && c.guestIdClaim() != null) {
            // A member's first sign-in, or the first after Google was linked: connect the row to this Auth0 account.
            int linked = jdbc.update("UPDATE guest_account SET idp_subject = ?, updated_at = ? WHERE guest_id = ? AND idp_subject IS DISTINCT FROM ?",
                    c.subject(), now, c.guestIdClaim(), c.subject());
            if (linked == 1 || !jdbc.queryForList("SELECT 1 FROM guest_account WHERE guest_id = ?", Integer.class, c.guestIdClaim()).isEmpty()) {
                id = c.guestIdClaim();
            }
        }
        if (id == null) {
            if (email == null && phone == null) return null;
            id = UUID.randomUUID();
            try {
                jdbc.update("""
                        INSERT INTO guest_account (guest_id, idp_subject, email, first_name, last_name, mobile_e164, source, email_verified, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, 'SELF_REGISTERED', ?, ?, ?)""",
                        id, c.subject(), email, c.firstName() == null ? "" : c.firstName().strip(), c.lastName() == null ? "" : c.lastName().strip(),
                        phone, Boolean.TRUE.equals(c.emailVerified()), now, now);
            } catch (DuplicateKeyException e) {
                // The email belongs to another account (a member whose Google sign-in was not linked: unverified email).
                // Keep the profile working without a row; staff can merge the records (D-164).
                log.warn("guest_account email clash for a new website account");
                return null;
            }
            return id;
        }
        if (email != null) {
            try {
                jdbc.update("""
                        UPDATE guest_account SET email = ?, email_verified = ?, updated_at = ?
                        WHERE guest_id = ? AND (email IS DISTINCT FROM ? OR email_verified <> ?)""",
                        email, Boolean.TRUE.equals(c.emailVerified()), now, id, email, Boolean.TRUE.equals(c.emailVerified()));
            } catch (DuplicateKeyException e) {
                log.warn("guest_account email clash for guest {}", id);
            }
        }
        return id;
    }

    private void audit(String caller, String requestedBy, String action, UUID entity, Object details, String reason, boolean ok) {
        String actor = requestedBy == null || requestedBy.isBlank() ? caller : caller + "/" + requestedBy;
        jdbc.update("""
                INSERT INTO audit_event (id, occurred_at, actor_label, action, entity_id, details_json, reason, correlation_id, outcome)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?)""",
                UUID.randomUUID(), Timestamp.from(Instant.now()), actor.length() > 100 ? actor.substring(0, 100) : actor, action, entity,
                details == null ? null : json.writeValueAsString(details), reason, CorrelationIdFilter.current(), ok ? "SUCCESS" : "FAILURE");
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "IDENTITY_UNAVAILABLE", "The identity system is unavailable. Try again shortly.");
    }
}
