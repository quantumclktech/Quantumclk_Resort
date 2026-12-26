package com.quantumclk.erp.access.employee;

import com.quantumclk.erp.access.employee.AuditLog.Actor;
import com.quantumclk.erp.access.identity.Blocklist;
import com.quantumclk.erp.access.identity.IdentityAdmin;
import com.quantumclk.erp.access.identity.IdentitySteps;
import com.quantumclk.erp.access.identity.InviteMailer;
import com.quantumclk.erp.access.identity.PermissionChanges;
import com.quantumclk.erp.access.membership.IdentityNumbers;
import com.quantumclk.erp.access.web.ApiException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Account management after onboarding (AUTHENTICATION §7). Order is always the identity provider (Auth0) first, then the
 * ERP row: if Auth0 fails nothing changes (fail closed); if the DB fails afterwards, the status sync repairs it.
 */
@Service
public class AccountService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AccountService.class);
    private final IdentityRepairs repairs;
    private final GrantService grants;

    static final int RESEND_LIMIT_PER_HOUR = 3;
    private static final List<String> JOB_ROLES = Arrays.stream(JobRole.values()).map(Enum::name).toList();

    private final EmployeeRepository employees;
    private final IdentityAdmin identity;
    private final InviteMailer invites;
    private final Blocklist blocklist;
    private final PermissionChanges permChanges;
    private final AuditLog audit;
    private final TransactionTemplate tx;
    private final JdbcTemplate jdbc;
    private final IdentityNumbers ids;

    /** Fields an Admin may edit (D-391); null = unchanged. pan is the normalised full PAN, never stored or logged. */
    public record EditCommand(int version, String firstName, String lastName, String mobile, Boolean whatsappOptIn, String pan) {
        @Override public String toString() { return "EditCommand[v" + version + "]"; }
    }

    AccountService(EmployeeRepository employees, IdentityAdmin identity, InviteMailer invites, Blocklist blocklist,
                   PermissionChanges permChanges, AuditLog audit, TransactionTemplate tx, JdbcTemplate jdbc, IdentityNumbers ids,
                   IdentityRepairs repairs, GrantService grants) {
        this.repairs = repairs;
        this.grants = grants;
        this.permChanges = permChanges;
        this.ids = ids;
        this.employees = employees;
        this.identity = identity;
        this.invites = invites;
        this.blocklist = blocklist;
        this.audit = audit;
        this.tx = tx;
        this.jdbc = jdbc;
    }

    public EmployeeView setActive(UUID id, boolean active, String reason, Actor actor) {
        requireReason(reason);
        return tx.execute(s -> {
            guardAdmins();
            Employee e = locked(id);
            String kc = linked(e);
            if (!active) {
                if (e.getId().equals(actor.id())) throw conflict("You can't deactivate your own account.");
                if ("ADMIN".equals(e.getJobRole()) && otherUsableAdmins(e.getId()) == 0)
                    throw conflict("This is the last active administrator; add another one first.");
                // Block first (D-448): a blocked person can't sign in or refresh a token. If ending the sessions is then
                // refused, the deactivation still completes and the audit says so (D-450): the blocklist below stops the
                // last access token, so nothing is left that works.
                upstream(() -> identity.setEnabled(kc, false));
                String notEnded = null;
                try {
                    identity.logout(kc);
                } catch (IdentityAdmin.Unavailable ex) {
                    log.warn("Deactivated, but the identity system refused to end the sessions: {} ({})", ex.getMessage(),
                            ex.getCause() == null ? "no cause" : ex.getCause().getMessage());
                    notEnded = "sessions not ended: " + ex.getMessage();
                }
                blocklist.add(kc); // the last access token stops working at once (D-370)
                grants.endAllFor(e.getId(), kc, actor);   // temporary grants end with the account (2.2-R6b, D-456)
                return change(e, "DISABLED", reason, "EMPLOYEE_DEACTIVATED", actor, notEnded);
            }
            upstream(() -> identity.setEnabled(kc, true));
            String next = upstream(() -> identity.getUser(kc))
                    .map(u -> EmployeeService.derive("INVITED", e.getInviteSentAt(), u, Instant.now())).orElse("INVITED");
            return change(e, next, reason, "EMPLOYEE_REACTIVATED", actor);
        });
    }

    public EmployeeView resendInvite(UUID id, Actor actor) {
        // The transaction returns the outcome; the error is thrown after commit so the INVITE_EMAIL_FAILED status is kept.
        Object outcome = tx.execute(s -> {
            Employee e = locked(id);
            String kc = linked(e);
            if (!List.of("INVITED", "INVITE_EXPIRED", "INVITE_EMAIL_FAILED").contains(e.getStatus()))
                throw conflict("Only employees who haven't finished setting up can get a new invite.");
            Integer recent = jdbc.queryForObject("""
                    SELECT count(*) FROM audit_event WHERE entity_id = ? AND action = 'EMPLOYEE_INVITE_RESENT'
                      AND occurred_at > now() - interval '1 hour'""", Integer.class, id);
            if (recent != null && recent >= RESEND_LIMIT_PER_HOUR)
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Invite already resent 3 times in the last hour.");
            try {
                String link = upstream(() -> identity.setupLink(kc, e.getEmail()));
                invites.send(e.getEmail(), e.getFirstName(), e.getJobRole(), actor.label(), link);
            } catch (IdentityAdmin.EmailFailed ex) {
                change(e, "INVITE_EMAIL_FAILED", "Invite email could not be sent", "EMPLOYEE_INVITE_FAILED", actor);
                return Boolean.FALSE;
            }
            e.inviteSent(Instant.now()); // a fresh 72 h link
            return change(e, "INVITED", null, "EMPLOYEE_INVITE_RESENT", actor);
        });
        if (Boolean.FALSE.equals(outcome))
            throw new ApiException(HttpStatus.BAD_GATEWAY, "UPSTREAM_FAILED", "The invite email could not be sent. Try again later.");
        return (EmployeeView) outcome;
    }

    /**
     * Edit (D-391). The row is flushed first so a duplicate mobile/PAN fails before Auth0 is touched; the name is then copied
     * to Auth0 inside the same transaction, so an Auth0 failure rolls the row back too. Audit has before/after of the changed
     * fields only; the PAN appears masked, as everywhere else.
     */
    public EmployeeView edit(UUID id, EditCommand c, Actor actor) {
        try {
            return tx.execute(s -> {
                Employee e = locked(id);
                if (c.version() != e.getVersion()) throw conflict("Someone else changed this employee; reload and try again.");
                String first = c.firstName() == null ? e.getFirstName() : c.firstName().strip();
                String last = c.lastName() == null ? e.getLastName() : c.lastName().strip();
                String mobile = c.mobile() == null ? e.getMobileE164() : c.mobile().replaceAll("[\\s-]", "");
                boolean whatsapp = c.whatsappOptIn() == null ? e.isWhatsappOptIn() : c.whatsappOptIn();
                String panHash = c.pan() == null ? e.getPanHash() : ids.hash(IdentityNumbers.PAN, c.pan());
                String panMasked = c.pan() == null ? e.getPanMasked() : IdentityNumbers.mask(IdentityNumbers.PAN, c.pan());

                Map<String, Object> before = new LinkedHashMap<>(), after = new LinkedHashMap<>();
                track(before, after, "firstName", e.getFirstName(), first);
                track(before, after, "lastName", e.getLastName(), last);
                track(before, after, "mobile", e.getMobileE164(), mobile);
                track(before, after, "whatsappOptIn", e.isWhatsappOptIn(), whatsapp);
                if (!Objects.equals(e.getPanHash(), panHash)) { before.put("pan", e.getPanMasked()); after.put("pan", panMasked); }
                if (after.isEmpty()) return EmployeeView.of(e);

                boolean nameChanged = after.containsKey("firstName") || after.containsKey("lastName");
                e.edit(first, last, mobile, whatsapp, panMasked, panHash, actor.idOrNil(), Instant.now());
                employees.saveAndFlush(e);
                if (nameChanged && e.getIdpSubject() != null) upstream(() -> identity.updateName(e.getIdpSubject(), first, last));
                audit.record(actor, "EMPLOYEE_UPDATED", id, before, after, null, true);
                return EmployeeView.of(e);
            });
        } catch (DataIntegrityViolationException ex) {
            throw EmployeeService.duplicate(ex);
        }
    }

    private static void track(Map<String, Object> before, Map<String, Object> after, String field, Object was, Object now) {
        if (!Objects.equals(was, now)) { before.put(field, was); after.put(field, now); }
    }

    /**
     * Reset OTP (2.0 §2A step 6, D-392): for a lost phone. Removes the MFA enrolments and ends every session; the employee
     * signs in with their password and enrols a new OTP app. Never on yourself (you'd lock yourself out mid-action).
     */
    public EmployeeView resetOtp(UUID id, String reason, Actor actor) {
        requireReason(reason);
        return tx.execute(s -> {
            Employee e = locked(id);
            String kc = linked(e);
            if (e.getId().equals(actor.id())) throw conflict("You can't reset your own OTP; ask another administrator.");
            // Sessions end first (D-448): if removing the factors is then refused, only a sign-out happened.
            upstream(() -> IdentitySteps.run(s2 -> {
                s2.call(() -> identity.logout(kc));
                s2.call(() -> identity.resetMfa(kc));
            }));
            permChanges.mark(kc);   // the last token stops at its next call (D-434)
            audit.record(actor, "EMPLOYEE_OTP_RESET", id, null, null, reason, true);
            return EmployeeView.of(e);
        });
    }

    public EmployeeView changeRole(UUID id, JobRole role, String reason, Actor actor) {
        requireReason(reason);
        return tx.execute(s -> {
            guardAdmins();
            Employee e = locked(id);
            String kc = linked(e);
            if (role.name().equals(e.getJobRole())) return EmployeeView.of(e);
            if ("ADMIN".equals(e.getJobRole())) {
                if (e.getId().equals(actor.id())) throw conflict("You can't remove your own administrator role.");
                if (otherUsableAdmins(e.getId()) == 0) throw conflict("This is the last active administrator; add another one first.");
            }
            // Sessions end first, then the role changes; a failure puts the old role back (D-448, D-449, Q-219).
            // A repair record covers a failed undo or a crash: the sync job then sets Auth0 back from access_db (D-449).
            String old = e.getJobRole();
            upstream(() -> repairs.around(id, "role change " + old + " to " + role.name(), s2 -> {
                s2.call(() -> identity.logout(kc));
                s2.change(() -> identity.replaceJobRole(kc, role.name(), JOB_ROLES), () -> identity.replaceJobRole(kc, old, JOB_ROLES));
            }));
            permChanges.mark(kc);   // the old token is refused at its next call; the new role comes with the next sign-in (D-434)
            String before = e.getJobRole();
            e.setJobRole(role.name(), actor.idOrNil(), Instant.now());
            employees.save(e);
            audit.record(actor, "EMPLOYEE_ROLE_CHANGED", id, Map.of("jobRole", before), Map.of("jobRole", role.name()), reason, true);
            return EmployeeView.of(e);
        });
    }

    /** Serialises admin-count checks so two admins can't remove each other at the same moment. */
    private void guardAdmins() {
        jdbc.queryForList("SELECT pg_advisory_xact_lock(7701)");
    }

    private int otherUsableAdmins(UUID except) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM employee WHERE job_role = 'ADMIN' AND status <> 'DISABLED' AND id <> ?",
                Integer.class, except);
        return n == null ? 0 : n;
    }

    private Employee locked(UUID id) {
        if (!employees.existsById(id)) throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Employee not found.");
        return employees.lockById(id).orElseThrow(() -> conflict("This employee is being updated right now; try again."));
    }

    private static String linked(Employee e) {
        if (e.getIdpSubject() == null) throw conflict("This employee's account isn't set up yet; use Retry first.");
        return e.getIdpSubject();
    }

    private EmployeeView change(Employee e, String status, String reason, String action, Actor actor) {
        return change(e, status, reason, action, actor, null);
    }

    /** {@code sessionsNotEnded}: why Auth0 kept the sessions, recorded in the audit (D-450); null when they ended. */
    private EmployeeView change(Employee e, String status, String reason, String action, Actor actor, String sessionsNotEnded) {
        String before = e.getStatus();
        e.setStatus(status, reason, actor.idOrNil(), Instant.now());
        employees.save(e);
        Map<String, Object> after = sessionsNotEnded == null ? Map.of("status", status)
                : Map.of("status", status, "sessionsEnded", false, "note", sessionsNotEnded);
        audit.record(actor, action, e.getId(), Map.of("status", before), after, reason, true);
        return EmployeeView.of(e);
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank())
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "A reason is required.");
    }

    private static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, "CONFLICT", message);
    }

    /** Shared with the temporary grants ({@link GrantService}): the same 502 messages for every admin action. */
    static void upstream(Runnable r) {
        upstream(() -> { r.run(); return null; });
    }

    static <T> T upstream(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (IdentityAdmin.Unavailable e) {
            // Logged with Auth0's HTTP status (e.g. 429 rate limit, 403 missing grant) so a "try again" can be explained.
            log.warn("Identity system call failed for an admin action: {} ({})", e.getMessage(),
                    e.getCause() == null ? "no cause" : e.getCause().getMessage());
            if (e instanceof IdentitySteps.Failed f && !f.undone())
                throw new ApiException(HttpStatus.BAD_GATEWAY, "UPSTREAM_FAILED", "The identity system is unavailable. Nothing was "
                        + "changed in the ERP; the sign-in system is being set back automatically. Try again later.");
            throw new ApiException(HttpStatus.BAD_GATEWAY, "UPSTREAM_FAILED", "The identity system is unavailable; nothing was changed. Try again.");
        }
    }
}
