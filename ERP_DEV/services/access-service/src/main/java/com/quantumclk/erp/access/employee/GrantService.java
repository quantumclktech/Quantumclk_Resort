package com.quantumclk.erp.access.employee;

import com.quantumclk.erp.access.employee.AuditLog.Actor;
import com.quantumclk.erp.access.identity.IdentityAdmin;
import com.quantumclk.erp.access.identity.PermissionChanges;
import com.quantumclk.erp.access.web.ApiException;
import com.quantumclk.erp.security.PermissionCatalog;
import com.quantumclk.erp.security.RoleBundles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Temporary grants (2.2-R6b plan §3; D-148, D-224, D-443, D-444, D-453…D-456): one extra permission for one employee
 * for a limited time, with a reason. {@code temporary_grant} (access_db) is the source; Auth0 holds a copy as a
 * user-level permission on erp-api, which RBAC adds to the token's {@code permissions} claim.
 * <p>
 * What can be granted (D-454): a catalogue permission that is ENFORCED or MENU and not machine-only; one the giver holds
 * (no escalation); not one the employee's job role already gives; never to yourself; ACTIVE employees only; one open
 * grant per employee and permission; 1 hour to {@code erp.grants.max-duration} (P7D, placeholder for Q-056). A
 * sensitive permission (D-440, D-453) is a FOUR_EYES grant that another Administrator approves (D-224, D-443);
 * otherwise it is DIRECT and active at once. The time counts from activation.
 * <p>
 * Auth0 order (D-448, D-455): activating adds the permission inside an identity-repair record (D-449), then writes the
 * change marker; ending removes it first, then the marker, then ends the sessions as best effort (D-450). If Auth0
 * refuses the removal the grant stays ACTIVE: the ERP never says "ended" while Auth0 still grants it.
 */
@Service
public class GrantService {

    private static final Logger log = LoggerFactory.getLogger(GrantService.class);
    /** An undecided four-eyes grant lapses after this, like a role request (D-444). */
    static final Duration REQUEST_LIFETIME = Duration.ofDays(7);

    public enum Kind { DIRECT, FOUR_EYES }

    public record View(UUID id, UUID employeeId, String employeeName, String username, String permission, String permissionLabel,
                       boolean sensitive, String kind, int durationHours, String reason, String status, UUID requestedBy,
                       String requestedByName, Instant requestedAt, UUID decidedBy, String decidedByName, Instant decidedAt,
                       String decisionReason, Instant startsAt, Instant expiresAt, Instant endedAt, String endedByName,
                       String endReason) { }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final EmployeeRepository employees;
    private final IdentityAdmin identity;
    private final IdentityRepairs repairs;
    private final PermissionChanges permChanges;
    private final AuditLog audit;
    private final PermissionCatalog catalog = PermissionCatalog.load();
    private final RoleBundles bundles = RoleBundles.load();
    private final long maxHours;

    GrantService(JdbcTemplate jdbc, TransactionTemplate tx, EmployeeRepository employees, IdentityAdmin identity,
                 IdentityRepairs repairs, PermissionChanges permChanges, AuditLog audit,
                 @Value("${erp.grants.max-duration:P7D}") Duration maxDuration) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.employees = employees;
        this.identity = identity;
        this.repairs = repairs;
        this.permChanges = permChanges;
        this.audit = audit;
        this.maxHours = maxDuration.toHours();
    }

    /** Give {@code permission} for {@code hours}. The caller has done the step-up (D-191). */
    public View give(UUID employeeId, String permission, int hours, String reason, Collection<String> callerPermissions, Actor actor) {
        UUID giver = requireEmployee(actor);
        String why = requireReason(reason);
        if (hours < 1 || hours > maxHours)
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOO_LONG", "A temporary grant lasts from 1 hour to " + maxHours + " hours.");
        PermissionCatalog.Permission p = grantable(permission);
        Employee e = employees.findById(employeeId).orElseThrow(GrantService::notFound);
        if (e.getId().equals(giver)) throw conflict("OWN_ACCOUNT", "You can't give yourself temporary access.");
        if (!callerPermissions.contains(permission))
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_YOURS_TO_GIVE", "You can only give a permission you hold yourself.");
        requireActive(e);
        if (heldByRole(e, permission)) throw conflict("ALREADY_HELD", "This employee's job role already gives this permission.");
        Kind kind = p.sensitive() ? Kind.FOUR_EYES : Kind.DIRECT;
        if (kind == Kind.FOUR_EYES && otherUsableAdmins(giver, employeeId) == 0)   // D-443: refuse, never proceed alone
            throw conflict("NO_SECOND_ADMIN", "Another administrator must approve this, and there is none. Nothing was changed.");

        UUID id = UUID.randomUUID();
        try {
            tx.executeWithoutResult(s -> {
                Employee locked = employees.lockById(employeeId).orElseThrow(() -> conflict("CONFLICT", "This employee is being updated right now; try again."));
                requireActive(locked);
                jdbc.update("""
                        INSERT INTO temporary_grant (id, employee_id, permission, kind, duration_hours, reason, requested_by, requested_at, status)
                        VALUES (?, ?, ?, ?, ?, ?, ?, now(), 'PENDING')""", id, employeeId, permission, kind.name(), hours, why, giver);
                audit.record(actor, "GRANT_CREATED", employeeId, null, details(id, permission, kind, hours), why, true);
                if (kind == Kind.DIRECT) activate(id, locked, permission, hours, why, actor);
            });
        } catch (DuplicateKeyException ex) {
            throw conflict("GRANT_OPEN", "This employee already has an open grant for this permission; end or decide it first.");
        }
        return get(id);
    }

    /** Approve a four-eyes grant: an Administrator other than the requester. The caller has done the step-up. */
    public View approve(UUID grantId, Collection<String> callerPermissions, Actor actor) {
        expireRequests();
        UUID decider = requireEmployee(actor);
        try {
            tx.executeWithoutResult(s -> {
                Row r = lockedOpen(grantId);
                if (r.requestedBy().equals(decider)) throw conflict("OWN_REQUEST", "You can't approve your own request; another administrator must.");
                if (r.employeeId().equals(decider)) throw conflict("OWN_ACCOUNT", "You can't approve temporary access for yourself.");
                if (!callerPermissions.contains(r.permission()))
                    throw new ApiException(HttpStatus.FORBIDDEN, "NOT_YOURS_TO_GIVE", "You can only give a permission you hold yourself.");
                Employee e = employees.lockById(r.employeeId()).orElseThrow(() -> conflict("CONFLICT", "This employee is being updated right now; try again."));
                if (!"ACTIVE".equals(e.getStatus()) || e.getIdpSubject() == null || heldByRole(e, r.permission()))
                    throw conflict("EMPLOYEE_CHANGED", "This employee changed since the request; ask again.");
                jdbc.update("UPDATE temporary_grant SET decided_by = ?, decided_at = now() WHERE id = ?", decider, grantId);
                audit.record(actor, "GRANT_APPROVED", r.employeeId(), null, details(grantId, r.permission(), r.kind(), r.hours()), r.reason(), true);
                activate(grantId, e, r.permission(), r.hours(), r.reason(), actor);
            });
        } catch (ApiException ex) {
            if (ex.status != HttpStatus.BAD_GATEWAY) throw ex;
            // Auth0 refused: nothing changed (rolled back). Keep the grant, marked FAILED, so it can be approved again.
            tx.executeWithoutResult(s -> {
                jdbc.update("UPDATE temporary_grant SET status = 'FAILED', decided_by = ?, decided_at = now() WHERE id = ? AND status IN ('PENDING', 'FAILED')",
                        decider, grantId);
                Row r = row(grantId);
                audit.record(actor, "GRANT_FAILED", r.employeeId(), null, details(grantId, r.permission(), r.kind(), r.hours()), ex.getMessage(), false);
            });
            throw ex;
        }
        return get(grantId);
    }

    public View reject(UUID grantId, String reason, Actor actor) {
        String why = requireReason(reason);
        expireRequests();
        UUID decider = requireEmployee(actor);
        tx.executeWithoutResult(s -> {
            Row r = lockedOpen(grantId);
            if (r.requestedBy().equals(decider)) throw conflict("OWN_REQUEST", "Cancel your own request instead of rejecting it.");
            jdbc.update("UPDATE temporary_grant SET status = 'REJECTED', decided_by = ?, decided_at = now(), decision_reason = ? WHERE id = ?",
                    decider, why, grantId);
            audit.record(actor, "GRANT_REJECTED", r.employeeId(), null, details(grantId, r.permission(), r.kind(), r.hours()), why, true);
        });
        return get(grantId);
    }

    /** Only the requester cancels a grant still waiting; decided_by stays empty (the DB forbids requester = decider). */
    public View cancel(UUID grantId, Actor actor) {
        UUID caller = requireEmployee(actor);
        tx.executeWithoutResult(s -> {
            Row r = lockedOpen(grantId);
            if (!r.requestedBy().equals(caller))
                throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Only the person who asked can cancel this request.");
            jdbc.update("UPDATE temporary_grant SET status = 'CANCELLED', decided_at = now() WHERE id = ?", grantId);
            audit.record(actor, "GRANT_CANCELLED", r.employeeId(), null, details(grantId, r.permission(), r.kind(), r.hours()), null, true);
        });
        return get(grantId);
    }

    /** End an ACTIVE grant early. The caller has done the step-up. */
    public View revoke(UUID grantId, String reason, Actor actor) {
        String why = requireReason(reason);
        requireEmployee(actor);
        tx.executeWithoutResult(s -> {
            Row r = lockedRow(grantId);
            if (!"ACTIVE".equals(r.status())) throw conflict("NOT_ACTIVE", "This grant is already " + r.status().toLowerCase() + ".");
            Employee e = employees.lockById(r.employeeId()).orElseThrow(() -> conflict("CONFLICT", "This employee is being updated right now; try again."));
            end(grantId, r, e.getIdpSubject(), "REVOKED", "GRANT_REVOKED", why, actor);
        });
        return get(grantId);
    }

    /** Every grant for a {@code grants.manage} holder; newest first, at most 200. */
    public List<View> list(String status) {
        expireRequests();
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(SELECT);
        if (status != null && !status.isBlank()) {
            sql.append(" WHERE g.status = ?");
            args.add(status.strip().toUpperCase());
        }
        sql.append(" ORDER BY g.requested_at DESC LIMIT 200");
        return jdbc.query(sql.toString(), view(), args.toArray());
    }

    /** One employee's grants, for the staff page; newest first. */
    public List<View> forEmployee(UUID employeeId) {
        expireRequests();
        return jdbc.query(SELECT + " WHERE g.employee_id = ? ORDER BY g.requested_at DESC LIMIT 200", view(), employeeId);
    }

    public View get(UUID id) {
        return jdbc.query(SELECT + " WHERE g.id = ?", view(), id).stream().findFirst().orElseThrow(GrantService::notFound);
    }

    /** Four-eyes grants not decided within 7 days lapse (hourly, and before every decision and list). */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1M")
    public void expireRequests() {
        List<Map<String, Object>> expired = jdbc.queryForList("""
                UPDATE temporary_grant SET status = 'EXPIRED', decided_at = now()
                WHERE status IN ('PENDING', 'FAILED') AND requested_at < ? RETURNING id, employee_id, permission, kind, duration_hours""",
                Timestamp.from(Instant.now().minus(REQUEST_LIFETIME)));
        for (Map<String, Object> m : expired) {
            audit.record(Actor.SYNC_JOB, "GRANT_EXPIRED", (UUID) m.get("employee_id"), null,
                    details((UUID) m.get("id"), (String) m.get("permission"), Kind.valueOf((String) m.get("kind")),
                            ((Number) m.get("duration_hours")).intValue()), "Not decided within 7 days", true);
        }
        if (!expired.isEmpty()) log.info("Expired {} undecided temporary grant(s)", expired.size());
    }

    /**
     * The expiry job (plan §3.6, D-456): every minute, ACTIVE grants whose time is up are removed from Auth0 and marked
     * EXPIRED. A grant another instance holds is skipped (SKIP LOCKED), and one Auth0 refuses stays ACTIVE and is tried
     * again next minute, so the permission outlives its expiry by about a minute, or as long as Auth0 refuses.
     */
    @Scheduled(initialDelayString = "${erp.grants.expiry-initial-delay:PT1M}", fixedDelayString = "${erp.grants.expiry-interval:PT1M}")
    public void expireDue() {
        List<UUID> due = jdbc.queryForList("""
                SELECT id FROM temporary_grant WHERE status = 'ACTIVE' AND expires_at <= now() ORDER BY expires_at LIMIT 100""", UUID.class);
        int ended = 0;
        for (UUID id : due) {
            try {
                if (Boolean.TRUE.equals(tx.execute(s -> expireOne(id)))) ended++;
            } catch (RuntimeException e) {
                log.warn("Temporary grant {} is past its expiry but still active; retrying next run: {}", id, e.getMessage());
            }
        }
        if (ended > 0) log.info("Expired {} temporary grant(s)", ended);
    }

    private boolean expireOne(UUID id) {
        Row r = jdbc.query(ROW_SQL + " AND status = 'ACTIVE' AND expires_at <= now() FOR UPDATE SKIP LOCKED", ROW, id)
                .stream().findFirst().orElse(null);
        if (r == null) return false;                                   // ended meanwhile, or another instance has it
        Employee e = employees.lockById(r.employeeId()).orElse(null);  // skips a locked employee: tried again next run
        if (e == null) return false;
        end(id, r, e.getIdpSubject(), "EXPIRED", "GRANT_EXPIRED", "Expired", Actor.SYNC_JOB);
        return true;
    }

    /**
     * Deactivation (plan §3.7, D-456), inside {@link AccountService#setActive} after the account is blocked: ACTIVE grants
     * become REVOKED and waiting ones CANCELLED. The Auth0 removal is best effort here, like ending the sessions (D-450):
     * the account is already blocked, so nothing can use the permission; if Auth0 refuses, a repair record makes the sync
     * job remove it (D-449), before a reactivation could bring it back.
     */
    void endAllFor(UUID employeeId, String sub, Actor actor) {
        List<Map<String, Object>> active = jdbc.queryForList(
                "SELECT id, permission FROM temporary_grant WHERE employee_id = ? AND status = 'ACTIVE' FOR UPDATE", employeeId);
        if (!active.isEmpty()) {
            List<String> perms = active.stream().map(m -> (String) m.get("permission")).toList();
            boolean removed = true;
            if (sub != null) {
                try {
                    identity.removePermissions(sub, perms);
                } catch (IdentityAdmin.Unavailable ex) {
                    removed = false;
                    repairs.request(employeeId, "temporary grants left in Auth0 at deactivation");
                    log.warn("Employee {} deactivated, but Auth0 kept their temporary grants; the repair job removes them: {}", employeeId, ex.getMessage());
                }
            }
            for (Map<String, Object> m : active) {
                UUID id = (UUID) m.get("id");
                jdbc.update("UPDATE temporary_grant SET status = 'REVOKED', ended_at = now(), ended_by = ?, end_reason = ? WHERE id = ?",
                        actor.id(), DEACTIVATED, id);
                Map<String, Object> after = new LinkedHashMap<>();
                after.put("grantId", id.toString());
                after.put("permission", m.get("permission"));
                after.put("status", "REVOKED");
                after.put("removedInAuth0", removed);
                audit.record(actor, "GRANT_REVOKED", employeeId, Map.of("status", "ACTIVE"), after, DEACTIVATED, true);
            }
        }
        List<Map<String, Object>> waiting = jdbc.queryForList("""
                UPDATE temporary_grant SET status = 'CANCELLED', decided_at = now(), decision_reason = ?
                WHERE employee_id = ? AND status IN ('PENDING', 'FAILED') RETURNING id, permission, kind, duration_hours""",
                DEACTIVATED, employeeId);
        for (Map<String, Object> m : waiting) {
            audit.record(actor, "GRANT_CANCELLED", employeeId, null, details((UUID) m.get("id"), (String) m.get("permission"),
                    Kind.valueOf((String) m.get("kind")), ((Number) m.get("duration_hours")).intValue()), DEACTIVATED, true);
        }
    }

    static final String DEACTIVATED = "Employee deactivated";

    // ---- Auth0 ----------------------------------------------------------------------------------------------------

    /** Adds the permission in Auth0 (undone on failure; a failed undo leaves a repair record, D-449), then marks ACTIVE. */
    private void activate(UUID grantId, Employee e, String permission, int hours, String reason, Actor actor) {
        String sub = e.getIdpSubject();
        AccountService.upstream(() -> repairs.around(e.getId(), "temporary grant " + permission, steps ->
                steps.change(() -> identity.addPermissions(sub, List.of(permission)), () -> identity.removePermissions(sub, List.of(permission)))));
        permChanges.mark(sub);   // the current token is refused at its next call; the new one carries the grant (D-434)
        Instant start = Instant.now();
        Instant end = start.plus(Duration.ofHours(hours));
        jdbc.update("UPDATE temporary_grant SET status = 'ACTIVE', starts_at = ?, expires_at = ? WHERE id = ?",
                Timestamp.from(start), Timestamp.from(end), grantId);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("grantId", grantId.toString());
        after.put("permission", permission);
        after.put("expiresAt", end.toString());
        audit.record(actor, "GRANT_ACTIVATED", e.getId(), null, after, reason, true);
    }

    /**
     * Removes the permission in Auth0 first (502 and nothing changed if refused), then the marker, then ends the
     * sessions as best effort, then records the end. Used by revoke and the expiry job.
     */
    private void end(UUID grantId, Row r, String sub, String status, String action, String reason, Actor actor) {
        boolean ended = true;
        if (sub != null) {
            AccountService.upstream(() -> identity.removePermissions(sub, List.of(r.permission())));
            permChanges.mark(sub);
            try {
                identity.logout(sub);
            } catch (IdentityAdmin.Unavailable ex) {
                ended = false;
                log.warn("Temporary grant {} ended, but the sessions were not ended: {}", grantId, ex.getMessage());
            }
        }
        jdbc.update("UPDATE temporary_grant SET status = ?, ended_at = now(), ended_by = ?, end_reason = ? WHERE id = ?",
                status, actor.id(), reason, grantId);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("grantId", grantId.toString());
        after.put("permission", r.permission());
        after.put("status", status);
        after.put("sessionsEnded", ended);
        audit.record(actor, action, r.employeeId(), Map.of("status", "ACTIVE"), after, reason, true);
    }

    // ---- helpers --------------------------------------------------------------------------------------------------

    private PermissionCatalog.Permission grantable(String code) {
        return catalog.find(code == null ? "" : code.strip())
                .filter(p -> !p.machineOnly())
                .filter(p -> p.status() == PermissionCatalog.Status.ENFORCED || p.status() == PermissionCatalog.Status.MENU)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "NOT_GRANTABLE",
                        "This permission can't be given as temporary access."));
    }

    private boolean heldByRole(Employee e, String permission) {
        return bundles.permissionsOf(e.getJobRole()).contains(permission);
    }

    private static void requireActive(Employee e) {
        if (!"ACTIVE".equals(e.getStatus()) || e.getIdpSubject() == null)
            throw conflict("EMPLOYEE_NOT_ACTIVE", "Temporary access can only be given to an active employee.");
    }

    private int otherUsableAdmins(UUID requester, UUID employee) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM employee WHERE job_role = 'ADMIN' AND status <> 'DISABLED' AND id <> ? AND id <> ?""",
                Integer.class, requester, employee);
        return n == null ? 0 : n;
    }

    private record Row(UUID employeeId, String permission, Kind kind, int hours, String reason, UUID requestedBy, String status) { }

    private static final String ROW_SQL = "SELECT employee_id, permission, kind, duration_hours, reason, requested_by, status FROM temporary_grant WHERE id = ?";

    private static final RowMapper<Row> ROW = (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), Kind.valueOf(rs.getString(3)),
            rs.getInt(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7));

    private Row row(UUID id) {
        return jdbc.query(ROW_SQL, ROW, id).stream().findFirst().orElseThrow(GrantService::notFound);
    }

    private Row lockedRow(UUID id) {
        return jdbc.query(ROW_SQL + " FOR UPDATE", ROW, id).stream().findFirst().orElseThrow(GrantService::notFound);
    }

    /** A grant still waiting for a decision: PENDING, or FAILED (approved, refused by Auth0). */
    private Row lockedOpen(UUID id) {
        Row r = lockedRow(id);
        if (!"PENDING".equals(r.status()) && !"FAILED".equals(r.status()))
            throw conflict("NOT_PENDING", "This request is already " + r.status().toLowerCase() + ".");
        return r;
    }

    private static final String SELECT = """
            SELECT g.id, g.employee_id, e.first_name || ' ' || e.last_name, e.username, g.permission, g.kind, g.duration_hours,
                   g.reason, g.status, g.requested_by, q.first_name || ' ' || q.last_name, g.requested_at, g.decided_by,
                   d.first_name || ' ' || d.last_name, g.decided_at, g.decision_reason, g.starts_at, g.expires_at, g.ended_at,
                   n.first_name || ' ' || n.last_name, g.end_reason
            FROM temporary_grant g JOIN employee e ON e.id = g.employee_id
            LEFT JOIN employee q ON q.id = g.requested_by LEFT JOIN employee d ON d.id = g.decided_by
            LEFT JOIN employee n ON n.id = g.ended_by""";

    private RowMapper<View> view() {
        return (rs, i) -> {
            String code = rs.getString(5);
            var p = catalog.find(code);
            return new View(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), code,
                    p.map(PermissionCatalog.Permission::label).orElse(code), p.map(PermissionCatalog.Permission::sensitive).orElse(false),
                    rs.getString(6), rs.getInt(7), rs.getString(8), rs.getString(9), rs.getObject(10, UUID.class), rs.getString(11),
                    instant(rs.getTimestamp(12)), rs.getObject(13, UUID.class), rs.getString(14), instant(rs.getTimestamp(15)),
                    rs.getString(16), instant(rs.getTimestamp(17)), instant(rs.getTimestamp(18)), instant(rs.getTimestamp(19)),
                    rs.getString(20), rs.getString(21));
        };
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private static Map<String, Object> details(UUID grantId, String permission, Kind kind, int hours) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("grantId", grantId.toString());
        m.put("permission", permission);
        m.put("kind", kind.name());
        m.put("hours", hours);
        return m;
    }

    private static String requireReason(String reason) {
        if (reason == null || reason.isBlank())
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "A reason is required.");
        return reason.strip();
    }

    private static UUID requireEmployee(Actor actor) {
        if (actor.id() == null)
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Only a signed-in ERP employee can work with temporary access.");
        return actor.id();
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Not found.");
    }
}
