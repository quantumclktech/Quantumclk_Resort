package com.quantumclk.erp.access.employee;

import com.quantumclk.erp.access.employee.AuditLog.Actor;
import com.quantumclk.erp.access.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Role requests (2.2-R6a plan §3.3, §3.4; D-222, D-224, D-443, D-444). A caller whose assignable-roles rows say REQUEST
 * (a Manager, {@code roles.request}) asks for a role; an Admin ({@code roles.assign}) approves or rejects. A sensitive
 * role (ADMIN) asked for by an Admin is a FOUR_EYES request that <b>another</b> Admin approves. Approving goes through
 * {@link AccountService#changeRole} (Auth0 first, sessions ended, change marker, audit), so a request changes nothing
 * that a direct role change wouldn't. Every step is audited against the employee, so it shows in their history.
 * <p>
 * Rules: one pending request per employee; requester ≠ decider (also a DB CHECK); the employee must still have the
 * role the request was made from and not be disabled; requests expire after 7 days; an Auth0 failure leaves the role
 * unchanged and the request FAILED, which can be approved again.
 */
@Service
public class RoleRequestService {

    private static final Logger log = LoggerFactory.getLogger(RoleRequestService.class);
    static final Duration LIFETIME = Duration.ofDays(7);   // D-444

    public enum Kind { REQUEST, FOUR_EYES }

    public record View(UUID id, UUID employeeId, String employeeName, String username, String fromRole, String toRole, String kind,
                       String reason, String status, UUID requestedBy, String requestedByName, Instant requestedAt,
                       UUID decidedBy, String decidedByName, Instant decidedAt, String decisionReason, Instant expiresAt) { }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final RoleAssignmentPolicy policy;
    private final AssignmentService assignments;
    private final AccountService accounts;
    private final EmployeeRepository employees;
    private final AuditLog audit;

    RoleRequestService(JdbcTemplate jdbc, TransactionTemplate tx, RoleAssignmentPolicy policy, AssignmentService assignments,
                       AccountService accounts, EmployeeRepository employees, AuditLog audit) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.policy = policy;
        this.assignments = assignments;
        this.accounts = accounts;
        this.employees = employees;
        this.audit = audit;
    }

    /** Ask for {@code to} for the employee. {@code stepUp} runs for a FOUR_EYES request (D-191). */
    public View create(UUID employeeId, JobRole to, String reason, Collection<String> permissions, Actor actor, Runnable stepUp) {
        Employee e = employees.findById(employeeId).orElseThrow(RoleRequestService::notFound);
        UUID requester = requireEmployee(actor);
        if (e.getId().equals(requester)) throw conflict("OWN_ACCOUNT", "You can't ask for a role for yourself.");
        Kind kind = switch (policy.decide(permissions, to)) {
            case REQUEST -> Kind.REQUEST;
            case FOUR_EYES -> Kind.FOUR_EYES;
            case GIVE -> throw conflict("NO_APPROVAL_NEEDED", "You can give this role yourself: use Change role.");
            case DENIED -> throw AssignmentService.roleNotAllowed(to);
        };
        if (kind == Kind.FOUR_EYES) stepUp.run();
        JobRole from = JobRole.valueOf(e.getJobRole());
        if (from == to) throw conflict("NO_CHANGE", "This employee already has that role.");
        if ("DISABLED".equals(e.getStatus())) throw conflict("EMPLOYEE_NOT_ACTIVE", "This employee is deactivated.");
        assignments.requireRoleFitsMainDepartment(employeeId, to);
        if (kind == Kind.FOUR_EYES && otherUsableAdmins(requester) == 0)   // D-443: refuse, never proceed alone
            throw conflict("NO_SECOND_ADMIN", "Another administrator must approve this, and there is none. Nothing was changed.");

        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        try {
            tx.executeWithoutResult(s -> {
                jdbc.update("""
                        INSERT INTO role_request (id, employee_id, from_role, to_role, kind, reason, requested_by, requested_at, status, expires_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?)""",
                        id, employeeId, from.name(), to.name(), kind.name(), reason.strip(), requester, Timestamp.from(now),
                        Timestamp.from(now.plus(LIFETIME)));
                audit.record(actor, "ROLE_REQUEST_CREATED", employeeId, Map.of("jobRole", from.name()),
                        details(id, to, kind), reason.strip(), true);
            });
        } catch (DuplicateKeyException ex) {
            throw conflict("REQUEST_PENDING", "This employee already has an open role request; decide or cancel it first.");
        }
        return get(id);
    }

    /** Approve: an Admin other than the requester; applies the role change. The caller has done the step-up. */
    public View approve(UUID requestId, Collection<String> permissions, Actor actor) {
        expireOld();
        UUID decider = requireEmployee(actor);
        try {
            tx.executeWithoutResult(s -> {
                Row r = lockedOpen(requestId);
                if (r.requestedBy().equals(decider)) throw conflict("OWN_REQUEST", "You can't approve your own request; another administrator must.");
                var decision = policy.decide(permissions, r.to());
                if (decision != RoleAssignmentPolicy.Decision.GIVE && decision != RoleAssignmentPolicy.Decision.FOUR_EYES)
                    throw AssignmentService.roleNotAllowed(r.to());
                Employee e = employees.findById(r.employeeId()).orElseThrow(RoleRequestService::notFound);
                if (!r.from().name().equals(e.getJobRole()) || "DISABLED".equals(e.getStatus()))
                    throw conflict("EMPLOYEE_CHANGED", "This employee changed since the request; ask again.");
                assignments.requireRoleFitsMainDepartment(r.employeeId(), r.to());
                accounts.changeRole(r.employeeId(), r.to(), r.reason(), actor);
                jdbc.update("UPDATE role_request SET status = 'APPROVED', decided_by = ?, decided_at = now() WHERE id = ?", decider, requestId);
                audit.record(actor, "ROLE_REQUEST_APPROVED", r.employeeId(), null, details(requestId, r.to(), r.kind()), r.reason(), true);
            });
        } catch (ApiException ex) {
            if (ex.status != HttpStatus.BAD_GATEWAY) throw ex;
            // Auth0 refused: nothing changed (the transaction rolled back). Keep the request, marked FAILED, for a retry.
            tx.executeWithoutResult(s -> {
                jdbc.update("UPDATE role_request SET status = 'FAILED', decided_by = ?, decided_at = now() WHERE id = ? AND status IN ('PENDING', 'FAILED')",
                        decider, requestId);
                Row r = row(requestId);
                audit.record(actor, "ROLE_REQUEST_FAILED", r.employeeId(), null, details(requestId, r.to(), r.kind()), ex.getMessage(), false);
            });
            throw ex;
        }
        return get(requestId);
    }

    public View reject(UUID requestId, String reason, Actor actor) {
        if (reason == null || reason.isBlank())
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "A reason is required to reject a request.");
        expireOld();
        UUID decider = requireEmployee(actor);
        tx.executeWithoutResult(s -> {
            Row r = lockedOpen(requestId);
            if (r.requestedBy().equals(decider)) throw conflict("OWN_REQUEST", "Cancel your own request instead of rejecting it.");
            jdbc.update("UPDATE role_request SET status = 'REJECTED', decided_by = ?, decided_at = now(), decision_reason = ? WHERE id = ?",
                    decider, reason.strip(), requestId);
            audit.record(actor, "ROLE_REQUEST_REJECTED", r.employeeId(), null, details(requestId, r.to(), r.kind()), reason.strip(), true);
        });
        return get(requestId);
    }

    /** Only the requester cancels; decided_by stays empty (the DB forbids requester = decider). */
    public View cancel(UUID requestId, Actor actor) {
        UUID caller = requireEmployee(actor);
        tx.executeWithoutResult(s -> {
            Row r = lockedOpen(requestId);
            if (!r.requestedBy().equals(caller))
                throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Only the person who asked can cancel this request.");
            jdbc.update("UPDATE role_request SET status = 'CANCELLED', decided_at = now() WHERE id = ?", requestId);
            audit.record(actor, "ROLE_REQUEST_CANCELLED", r.employeeId(), null, details(requestId, r.to(), r.kind()), null, true);
        });
        return get(requestId);
    }

    /** All requests for a {@code roles.assign} holder, otherwise the caller's own; newest first, at most 200. */
    public List<View> list(String status, boolean all, Actor actor) {
        expireOld();
        StringBuilder sql = new StringBuilder(SELECT).append(" WHERE 1 = 1");
        List<Object> args = new java.util.ArrayList<>();
        if (status != null && !status.isBlank()) {
            sql.append(" AND r.status = ?");
            args.add(status.strip().toUpperCase());
        }
        if (!all) {
            sql.append(" AND r.requested_by = ?");
            args.add(requireEmployee(actor));
        }
        sql.append(" ORDER BY r.requested_at DESC LIMIT 200");
        return jdbc.query(sql.toString(), VIEW, args.toArray());
    }

    /** Marks PENDING requests past their expiry EXPIRED (hourly, and before every decision). */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1M")
    public void expireOld() {
        List<Map<String, Object>> expired = jdbc.queryForList("""
                UPDATE role_request SET status = 'EXPIRED', decided_at = now()
                WHERE status = 'PENDING' AND expires_at < now() RETURNING id, employee_id, to_role, kind""");
        for (Map<String, Object> m : expired) {
            UUID id = (UUID) m.get("id");
            audit.record(Actor.SYNC_JOB, "ROLE_REQUEST_EXPIRED", (UUID) m.get("employee_id"), null,
                    details(id, JobRole.valueOf((String) m.get("to_role")), Kind.valueOf((String) m.get("kind"))), "Not decided within 7 days", true);
        }
        if (!expired.isEmpty()) log.info("Expired {} role request(s)", expired.size());
    }

    public View get(UUID id) {
        return jdbc.query(SELECT + " WHERE r.id = ?", VIEW, id).stream().findFirst().orElseThrow(RoleRequestService::notFound);
    }

    // ---- helpers --------------------------------------------------------------------------------------------------

    private record Row(UUID employeeId, JobRole from, JobRole to, Kind kind, String reason, UUID requestedBy, String status) { }

    private Row lockedOpen(UUID id) {
        Row r = jdbc.query("SELECT employee_id, from_role, to_role, kind, reason, requested_by, status FROM role_request WHERE id = ? FOR UPDATE",
                ROW, id).stream().findFirst().orElseThrow(RoleRequestService::notFound);
        if (!"PENDING".equals(r.status()) && !"FAILED".equals(r.status()))
            throw conflict("NOT_PENDING", "This request is already " + r.status().toLowerCase() + ".");
        return r;
    }

    private Row row(UUID id) {
        return jdbc.query("SELECT employee_id, from_role, to_role, kind, reason, requested_by, status FROM role_request WHERE id = ?", ROW, id)
                .stream().findFirst().orElseThrow(RoleRequestService::notFound);
    }

    private static final RowMapper<Row> ROW = (rs, i) -> new Row(rs.getObject(1, UUID.class), JobRole.valueOf(rs.getString(2)),
            JobRole.valueOf(rs.getString(3)), Kind.valueOf(rs.getString(4)), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7));

    private static final String SELECT = """
            SELECT r.id, r.employee_id, e.first_name || ' ' || e.last_name, e.username, r.from_role, r.to_role, r.kind, r.reason,
                   r.status, r.requested_by, q.first_name || ' ' || q.last_name, r.requested_at, r.decided_by,
                   d.first_name || ' ' || d.last_name, r.decided_at, r.decision_reason, r.expires_at
            FROM role_request r JOIN employee e ON e.id = r.employee_id
            LEFT JOIN employee q ON q.id = r.requested_by LEFT JOIN employee d ON d.id = r.decided_by""";

    private static final RowMapper<View> VIEW = (rs, i) -> new View(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
            rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
            rs.getObject(10, UUID.class), rs.getString(11), instant(rs.getTimestamp(12)), rs.getObject(13, UUID.class), rs.getString(14),
            instant(rs.getTimestamp(15)), rs.getString(16), instant(rs.getTimestamp(17)));

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private int otherUsableAdmins(UUID except) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM employee WHERE job_role = 'ADMIN' AND status <> 'DISABLED' AND id <> ?",
                Integer.class, except);
        return n == null ? 0 : n;
    }

    private static Map<String, Object> details(UUID requestId, JobRole to, Kind kind) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("requestId", requestId.toString());
        m.put("jobRole", to.name());
        m.put("kind", kind.name());
        return m;
    }

    private static UUID requireEmployee(Actor actor) {
        if (actor.id() == null)
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Only a signed-in ERP employee can work with role requests.");
        return actor.id();
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Not found.");
    }
}
