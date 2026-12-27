package com.quantumclk.erp.access.employee;

import com.quantumclk.erp.access.assignment.Department;
import com.quantumclk.erp.access.assignment.DepartmentRepository;
import com.quantumclk.erp.access.assignment.PropertyRepository;
import com.quantumclk.erp.access.employee.AuditLog.Actor;
import com.quantumclk.erp.access.identity.IdentityAdmin;
import com.quantumclk.erp.access.identity.IdentitySteps;
import com.quantumclk.erp.access.identity.PermissionChanges;
import com.quantumclk.erp.access.web.ApiException;
import com.quantumclk.erp.access.web.FieldErrorsException;
import com.quantumclk.erp.security.Scope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Where employees work (2.2-R3 plan §3.2, §3.4; D-422, D-425; SOW §22 department-level control). access_db is the source;
 * every change is copied to Auth0 {@code app_metadata.erp_scope} so the staff-login Action can put it in the token.
 * Order as in {@link AccountService}: Auth0 first, then the rows, in one transaction (an Auth0 failure changes nothing).
 * When the employee has no Auth0 account yet, only the rows change and the sync job pushes the scope later.
 */
@Service
public class AssignmentService {

    private static final Logger log = LoggerFactory.getLogger(AssignmentService.class);

    /** Property code and department codes (primary first) as access_db holds them. */
    public record EmployeeScope(String property, List<String> departments) {
        public static final EmployeeScope NONE = new EmployeeScope(null, List.of());
    }

    public record DepartmentView(String code, String name) { }

    /** A department change (PUT …/assignment). role: the new job role when the new primary department needs one. */
    public record ChangeCommand(String primaryDepartment, List<String> departments, JobRole role, String reason) { }

    /**
     * Mover rule table (D-425): job roles allowed for a primary department, for the three roles that exist today.
     * Replaced by R6's assignable-roles table (D-222). Departments not listed have no job role yet (2.3+ add them), so
     * they can only be extra departments for now.
     */
    static final Map<String, Set<JobRole>> ROLES_FOR_PRIMARY = Map.of(
            "ADMIN", Set.of(JobRole.ADMIN, JobRole.MANAGER),
            "SALES", Set.of(JobRole.SALES_EXECUTIVE, JobRole.SALES_ADMIN),   // SALES_ADMIN and MEMBERSHIP: 2.2-R5, D-433
            "MEMBERSHIP", Set.of(JobRole.MEMBERSHIP),
            "HOUSEKEEPING", Set.of(JobRole.HOUSEKEEPING_SUPERVISOR, JobRole.HOUSEKEEPER));   // 2.3-M5, D-481

    /** Primary department when none is given (the V8 backfill rule, plan §9 point 1). */
    static final Map<JobRole, String> DEFAULT_PRIMARY = Map.of(
            JobRole.ADMIN, "ADMIN", JobRole.MANAGER, "ADMIN", JobRole.SALES_EXECUTIVE, "SALES",
            JobRole.SALES_ADMIN, "SALES", JobRole.MEMBERSHIP, "MEMBERSHIP",
            JobRole.HOUSEKEEPING_SUPERVISOR, "HOUSEKEEPING", JobRole.HOUSEKEEPER, "HOUSEKEEPING");

    private static final List<String> JOB_ROLES = java.util.Arrays.stream(JobRole.values()).map(Enum::name).toList();

    private final IdentityRepairs repairs;
    private final EmployeeRepository employees;
    private final DepartmentRepository departments;
    private final PropertyRepository properties;
    private final IdentityAdmin identity;
    private final PermissionChanges permChanges;
    private final AuditLog audit;
    private final TransactionTemplate tx;
    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final RoleAssignmentPolicy policy;

    AssignmentService(EmployeeRepository employees, DepartmentRepository departments, PropertyRepository properties,
                      IdentityAdmin identity, PermissionChanges permChanges, AuditLog audit, TransactionTemplate tx, JdbcTemplate jdbc,
                      RoleAssignmentPolicy policy, IdentityRepairs repairs) {
        this.repairs = repairs;
        this.policy = policy;
        this.permChanges = permChanges;
        this.employees = employees;
        this.departments = departments;
        this.properties = properties;
        this.identity = identity;
        this.audit = audit;
        this.tx = tx;
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
    }

    // ---- reading -------------------------------------------------------------------------------------------------

    public EmployeeScope scopeOf(UUID employeeId) {
        return scopesOf(List.of(employeeId)).getOrDefault(employeeId, EmployeeScope.NONE);
    }

    /** One query for a page of employees; employees without assignments are missing from the map. */
    public Map<UUID, EmployeeScope> scopesOf(Collection<UUID> employeeIds) {
        if (employeeIds.isEmpty()) return Map.of();
        Map<UUID, String> property = new HashMap<>();
        Map<UUID, List<String>> codes = new HashMap<>();
        named.query("""
                SELECT a.employee_id, p.code AS property, d.code AS department
                FROM employee_assignment a JOIN department d ON d.id = a.department_id JOIN property p ON p.id = a.property_id
                WHERE a.employee_id IN (:ids)
                ORDER BY a.employee_id, a.is_primary DESC, a.assigned_at, d.code""",
                new MapSqlParameterSource("ids", employeeIds), rs -> {
                    UUID id = rs.getObject("employee_id", UUID.class);
                    property.putIfAbsent(id, rs.getString("property"));
                    codes.computeIfAbsent(id, k -> new ArrayList<>()).add(rs.getString("department"));
                });
        Map<UUID, EmployeeScope> out = new HashMap<>();
        codes.forEach((id, list) -> out.put(id, new EmployeeScope(property.get(id), List.copyOf(list))));
        return out;
    }

    public EmployeeView withScope(EmployeeView v) {
        return v.withScope(scopeOf(v.id()));
    }

    /** Active departments of a property, by name (for the employee form). */
    public List<DepartmentView> departments(String propertyCode) {
        if (propertyCode == null) return List.of();
        return properties.findByCode(propertyCode)
                .map(p -> departments.findByPropertyIdAndStatusOrderByName(p.getId(), "ACTIVE").stream()
                        .map(d -> new DepartmentView(d.getCode(), d.getName())).toList())
                .orElse(List.of());
    }

    /**
     * The property an admin works on: the token's property claim (what the backend enforces, ADR-007 §1). During the
     * rollout (D-424) a token may carry no scope yet; then the caller's own assignment in access_db, and failing that
     * the only active property. Never read from the request. Null when none applies (e.g. a second property exists).
     */
    public String callerProperty(Jwt jwt) {
        Scope scope = Scope.of(jwt);
        if (scope.hasProperty()) return scope.property();
        String own = employees.findByIdpSubject(jwt.getSubject()).map(e -> scopeOf(e.getId()).property()).orElse(null);
        return own != null ? own : soleProperty();
    }

    /** The only ACTIVE property, or null when there are several (then a caller must have a scope). */
    public String soleProperty() {
        List<String> codes = jdbc.queryForList("SELECT code FROM property WHERE status = 'ACTIVE' LIMIT 2", String.class);
        return codes.size() == 1 ? codes.getFirst() : null;
    }

    // ---- validating and writing ------------------------------------------------------------------------------------

    /**
     * The departments to assign, primary first, all ACTIVE and in {@code propertyCode}. A missing primary takes the
     * role's default; the role must be allowed in the primary department (D-425). Problems are 400 field errors.
     */
    List<Department> resolve(String propertyCode, String primary, List<String> extras, JobRole role) {
        if (propertyCode == null)
            throw new ApiException(HttpStatus.CONFLICT, "NO_PROPERTY", "Your account is not assigned to a property yet; ask an administrator.");
        var property = properties.findByCode(propertyCode).filter(p -> p.isActive())
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "NO_PROPERTY", "Your property is not active."));
        String primaryCode = primary == null || primary.isBlank() ? DEFAULT_PRIMARY.get(role) : primary.strip();
        Map<String, String> problems = new LinkedHashMap<>();
        Department main = active(property.getId(), primaryCode);
        if (main == null) problems.put("primaryDepartment", "Unknown or inactive department: " + primaryCode);
        else if (role != null && !ROLES_FOR_PRIMARY.getOrDefault(main.getCode(), Set.of()).contains(role))
            problems.put("primaryDepartment", "A " + label(role) + " can't have " + main.getName() + " as main department.");
        List<Department> out = new ArrayList<>();
        if (main != null) out.add(main);
        Set<String> seen = new LinkedHashSet<>(List.of(primaryCode));
        for (String raw : extras == null ? List.<String>of() : extras) {
            if (raw == null || raw.isBlank()) continue;
            String code = raw.strip();
            if (!seen.add(code)) continue;
            Department d = active(property.getId(), code);
            if (d == null) problems.putIfAbsent("departments", "Unknown or inactive department: " + code);
            else out.add(d);
        }
        if (!problems.isEmpty()) throw new FieldErrorsException(problems);
        return out;
    }

    /** First assignment of a new employee, inside the caller's transaction (EmployeeService.create). */
    void assignInitial(Employee e, List<Department> deps, Actor actor) {
        Instant now = Instant.now();
        write(e.getId(), deps, actor, now);
        e.scopeChanged(actor.idOrNil(), now);
        audit.record(actor, "EMPLOYEE_ASSIGNMENT_CHANGED", e.getId(), scopeMap(EmployeeScope.NONE, null),
                scopeMap(new EmployeeScope(propertyCode(deps), codes(deps)), e.getJobRole()), null, true);
    }

    /**
     * Mover rule (D-226, D-425): replaces the employee's departments. A new primary department must allow the job role;
     * if it does not, the request carries the new role and the old one is removed in Auth0 (never kept alongside).
     * Role changes follow the role endpoint's rules: the assignable-roles table (D-442, RoleAssignmentPolicy), never the last or your
     * own ADMIN role. Every change pushes the scope, ends the employee's sessions and is audited.
     */
    public EmployeeView change(UUID id, ChangeCommand c, Actor actor, java.util.Collection<String> permissions, String callerProperty) {
        if (c.reason() == null || c.reason().isBlank())
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "A reason is required.");
        if (c.primaryDepartment() == null || c.primaryDepartment().isBlank())
            throw new FieldErrorsException(Map.of("primaryDepartment", "Choose the main department."));
        return tx.execute(s -> {
            jdbc.queryForList("SELECT pg_advisory_xact_lock(7701)");   // same lock as AccountService: admin-count checks
            if (!employees.existsById(id)) throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Employee not found.");
            Employee e = employees.lockById(id).orElseThrow(() -> conflict("This employee is being updated right now; try again."));
            EmployeeScope before = scopeOf(id);
            // An employee of another property is out of the caller's scope: 404, as if it did not exist (plan §3.3).
            if (before.property() != null && callerProperty != null && !before.property().equals(callerProperty))
                throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Employee not found.");
            String property = before.property() != null ? before.property() : callerProperty;
            JobRole current = JobRole.valueOf(e.getJobRole());
            List<Department> deps = resolve(property, c.primaryDepartment(), c.departments(), null);
            Department main = deps.getFirst();
            Set<JobRole> allowed = ROLES_FOR_PRIMARY.getOrDefault(main.getCode(), Set.of());
            if (allowed.isEmpty())
                throw new ApiException(HttpStatus.CONFLICT, "NO_ROLE_FOR_DEPARTMENT",
                        "No job role exists yet for " + main.getName() + "; it can only be an extra department for now.");
            JobRole next = c.role() != null ? c.role() : current;
            if (!allowed.contains(next)) {
                if (c.role() == null)
                    throw new ApiException(HttpStatus.CONFLICT, "ROLE_REQUIRED", "Moving to " + main.getName()
                            + " needs a new role: " + String.join(" or ", allowed.stream().map(AssignmentService::label).sorted().toList()) + ".");
                throw new ApiException(HttpStatus.CONFLICT, "ROLE_NOT_ALLOWED_IN_DEPARTMENT",
                        "A " + label(next) + " can't have " + main.getName() + " as main department.");
            }
            boolean roleChanges = next != current;
            if (roleChanges) {
                // Changing a role needs roles.assign, as before R6; the assignable-roles table then says which roles
                // (2.2-R6a, D-442, D-447; its employees.manage row covers create only), and a sensitive role needs
                // four-eyes (D-440).
                if (!permissions.contains("roles.assign"))
                    throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to do this.");
                switch (policy.decide(permissions, next)) {
                    case GIVE -> { }
                    case FOUR_EYES -> throw RoleAssignmentPolicy.approvalRequired(next);
                    default -> throw roleNotAllowed(next);
                }
                if (current == JobRole.ADMIN) {
                    if (e.getId().equals(actor.id())) throw conflict("You can't remove your own administrator role.");
                    Integer others = jdbc.queryForObject("SELECT count(*) FROM employee WHERE job_role = 'ADMIN' AND status <> 'DISABLED' AND id <> ?",
                            Integer.class, id);
                    if (others == null || others == 0) throw conflict("This is the last active administrator; add another one first.");
                }
            }
            EmployeeScope after = new EmployeeScope(property, codes(deps));
            if (after.equals(before) && !roleChanges) return EmployeeView.of(e).withScope(before);

            String sub = e.getIdpSubject();
            // Sessions end first, so the old scope doesn't live on in a refresh token (plan §3.2 step 3) and a refused
            // call changes nothing; then the role and the scope, each put back if a later call fails (D-448, D-449, Q-219).
            if (sub != null) upstream(() -> repairs.around(id, "department change" + (roleChanges ? " with role " + next.name() : ""), s2 -> {
                s2.call(() -> identity.logout(sub));
                if (roleChanges) s2.change(() -> identity.replaceJobRole(sub, next.name(), JOB_ROLES),
                        () -> identity.replaceJobRole(sub, current.name(), JOB_ROLES));
                s2.change(() -> identity.setScope(sub, after.property(), after.departments()), () -> {
                    if (before.property() != null) identity.setScope(sub, before.property(), before.departments());
                });
            }));
            if (sub != null) permChanges.mark(sub);   // nor in the last access token (2.2-R5 §3.4, D-434)
            Instant now = Instant.now();
            jdbc.update("DELETE FROM employee_assignment WHERE employee_id = ?", id);
            write(id, deps, actor, now);
            if (roleChanges) {
                e.setJobRole(next.name(), actor.idOrNil(), now);
                audit.record(actor, "EMPLOYEE_ROLE_CHANGED", id, Map.of("jobRole", current.name()), Map.of("jobRole", next.name()), c.reason(), true);
            }
            e.scopeChanged(actor.idOrNil(), now);
            if (sub != null) e.scopeSynced(now);
            employees.save(e);
            audit.record(actor, "EMPLOYEE_ASSIGNMENT_CHANGED", id, scopeMap(before, current.name()), scopeMap(after, next.name()), c.reason(), true);
            return EmployeeView.of(e).withScope(after);
        });
    }

    /**
     * Pushes access_db's scope to Auth0 when it is newer than the last push (sync job, after create). Skips employees
     * another instance is working on and those without an Auth0 account. Throws IdentityAdmin.Unavailable on failure,
     * so the caller can retry later.
     */
    public void pushScope(UUID id) {
        tx.executeWithoutResult(s -> employees.lockById(id).ifPresent(e -> {
            if (e.getIdpSubject() == null || !e.scopeNeedsSync()) return;
            EmployeeScope scope = scopeOf(id);
            if (scope.property() == null) return;
            identity.setScope(e.getIdpSubject(), scope.property(), scope.departments());
            e.scopeSynced(Instant.now());
            employees.save(e);
        }));
    }

    /** pushScope that only logs a failure; the sync job tries again. */
    void pushScopeQuietly(UUID id) {
        try {
            pushScope(id);
        } catch (RuntimeException ex) {
            log.warn("Scope push for employee {} deferred: {}", id, ex.getMessage());
        }
    }

    /**
     * Sets Auth0 back to access_db for an employee with an {@code identity_repair} row (2.2-R6a-F1 plan §3.3; D-449):
     * the job role and the scope, never the blocked flag (Auth0 owns it, AUTHENTICATION §1). Then it ends the sessions
     * if Auth0 allows it and writes the permission-change marker either way, so older tokens stop at the gateway
     * (D-434). Skips an employee another action holds; a refused role or scope call keeps the row for the next run.
     */
    public void repairIdentity(UUID id) {
        tx.executeWithoutResult(s -> {
            if (!employees.existsById(id)) { repairs.delete(id); return; }   // nothing left to repair
            employees.lockById(id).ifPresent(e -> {
                String sub = e.getIdpSubject();
                String reason = repairs.reason(id);
                if (reason == null) return;                                // repaired by another instance meanwhile
                if (sub == null) { repairs.delete(id); return; }           // no Auth0 account yet: nothing to set back
                EmployeeScope scope = scopeOf(id);
                identity.replaceJobRole(sub, e.getJobRole(), JOB_ROLES);
                if (scope.property() != null) identity.setScope(sub, scope.property(), scope.departments());
                // Temporary grants (2.2-R6b, D-455): Auth0's direct permissions become exactly the ACTIVE grants;
                // the strays are removed first (protective, D-448). The ERP is the only writer of direct permissions.
                java.util.Set<String> want = new java.util.TreeSet<>(jdbc.queryForList(
                        "SELECT permission FROM temporary_grant WHERE employee_id = ? AND status = 'ACTIVE'", String.class, id));
                java.util.Set<String> have = identity.directPermissions(sub);
                List<String> stray = have.stream().filter(p -> !want.contains(p)).sorted().toList();
                List<String> missing = want.stream().filter(p -> !have.contains(p)).toList();
                if (!stray.isEmpty()) identity.removePermissions(sub, stray);
                if (!missing.isEmpty()) identity.addPermissions(sub, missing);
                boolean ended = true;
                try {
                    identity.logout(sub);
                } catch (IdentityAdmin.Unavailable ex) {
                    ended = false;
                    log.warn("Identity repaired for employee {}, but the sessions were not ended: {}", id, ex.getMessage());
                }
                permChanges.mark(sub);
                repairs.delete(id);
                Map<String, Object> pushed = new LinkedHashMap<>();
                pushed.put("jobRole", e.getJobRole());
                pushed.put("property", scope.property());
                pushed.put("departments", scope.departments());
                pushed.put("grants", List.copyOf(want));
                pushed.put("sessionsEnded", ended);
                audit.record(Actor.SYNC_JOB, "IDENTITY_REPAIRED", id, null, pushed, reason, true);
            });
        });
    }

    // ---- helpers --------------------------------------------------------------------------------------------------

    private void write(UUID employeeId, List<Department> deps, Actor actor, Instant now) {
        for (int i = 0; i < deps.size(); i++) {
            Department d = deps.get(i);
            jdbc.update("""
                    INSERT INTO employee_assignment (id, employee_id, property_id, department_id, is_primary, assigned_by, assigned_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)""",
                    UUID.randomUUID(), employeeId, d.getPropertyId(), d.getId(), i == 0, actor.id(), Timestamp.from(now));
        }
    }

    private Department active(UUID propertyId, String code) {
        return departments.findByPropertyIdAndCode(propertyId, code).filter(Department::isActive).orElse(null);
    }

    private String propertyCode(List<Department> deps) {
        return properties.findById(deps.getFirst().getPropertyId()).orElseThrow().getCode();
    }

    private static List<String> codes(List<Department> deps) {
        return deps.stream().map(Department::getCode).toList();
    }

    private static Map<String, Object> scopeMap(EmployeeScope s, String jobRole) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("property", s.property());
        m.put("departments", s.departments());
        if (jobRole != null) m.put("jobRole", jobRole);
        return m;
    }

    /** 403: the assignable-roles table gives the caller no way to give this role (D-442). */
    public static ApiException roleNotAllowed(JobRole role) {
        return new ApiException(HttpStatus.FORBIDDEN, "ROLE_NOT_ALLOWED", "You can't give the " + label(role) + " role.");
    }

    /**
     * The role endpoint changes the role only inside the employee's main department (mover rule, D-425): a role that
     * needs another main department goes through a department change, which carries it.
     */
    public void requireRoleFitsMainDepartment(UUID id, JobRole role) {
        EmployeeScope scope = scopeOf(id);
        if (scope.departments().isEmpty()) return;   // not assigned yet (rollout): nothing to keep consistent
        String main = scope.departments().getFirst();
        if (!ROLES_FOR_PRIMARY.getOrDefault(main, Set.of()).contains(role))
            throw new ApiException(HttpStatus.CONFLICT, "ROLE_NOT_ALLOWED_IN_DEPARTMENT",
                    "A " + label(role) + " can't have " + main + " as main department; change the departments instead.");
    }

    static String label(JobRole r) {
        return switch (r) {
            case ADMIN -> "Administrator";
            case MANAGER -> "Manager";
            case SALES_ADMIN -> "Sales Admin";
            case MEMBERSHIP -> "Membership";
            case SALES_EXECUTIVE -> "Sales Executive";
            case HOUSEKEEPING_SUPERVISOR -> "Housekeeping Supervisor";
            case HOUSEKEEPER -> "Housekeeper";
        };
    }

    private static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, "CONFLICT", message);
    }

    private static void upstream(Runnable r) {
        try {
            r.run();
        } catch (IdentityAdmin.Unavailable e) {
            log.warn("Identity system call failed for a department change: {} ({})", e.getMessage(),
                    e.getCause() == null ? "no cause" : e.getCause().getMessage());
            if (e instanceof IdentitySteps.Failed f && !f.undone())
                throw new ApiException(HttpStatus.BAD_GATEWAY, "UPSTREAM_FAILED", "The identity system is unavailable. Nothing was "
                        + "changed in the ERP; the sign-in system is being set back automatically. Try again later.");
            throw new ApiException(HttpStatus.BAD_GATEWAY, "UPSTREAM_FAILED", "The identity system is unavailable; nothing was changed. Try again.");
        }
    }
}
