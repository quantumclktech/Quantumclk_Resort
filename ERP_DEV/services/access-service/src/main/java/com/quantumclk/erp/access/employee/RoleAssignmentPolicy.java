package com.quantumclk.erp.access.employee;

import com.quantumclk.erp.access.web.ApiException;
import com.quantumclk.erp.security.PermissionCatalog;
import com.quantumclk.erp.security.RoleBundles;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Who may give or ask for which job role (2.2-R6a plan §3.2; D-222, D-440, D-442, D-447). The rows of
 * {@code role_assignment_rule} name a <em>permission</em> (ADR-007 §1: code checks permissions, never role names), the
 * role it reaches and how: GIVE (applied at once) or REQUEST (an Admin decides). On top of the rows:
 * <ul>
 *   <li>a <b>sensitive</b> role (one bundling a sensitive permission, today ADMIN) is never given directly: a GIVE from
 *       {@code roles.assign} becomes FOUR_EYES (a second Admin approves, D-224); any other row for it is ignored;</li>
 *   <li>GIVE wins over REQUEST when the caller holds both.</li>
 * </ul>
 * The mover rule (role must fit the main department, D-425), "never yourself" and the last-Admin guard stay where they
 * are (AssignmentService, AccountService). The table is read on every decision: it is small and an edit applies at once.
 */
@Component
public class RoleAssignmentPolicy {

    public enum Mode { GIVE, REQUEST }

    public enum Decision { GIVE, FOUR_EYES, REQUEST, DENIED }

    public record Rule(String giverPermission, JobRole target, Mode mode) { }

    /** A row as shown to the web (GET /api/v1/admin/role-rules). */
    public record RuleView(String giverPermission, String targetRole, String mode, boolean sensitive) { }

    static final String SENSITIVE_GIVER = "roles.assign";

    private final JdbcTemplate jdbc;
    private final Set<String> sensitiveRoles;

    RoleAssignmentPolicy(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.sensitiveRoles = Set.copyOf(RoleBundles.load().sensitiveRoles(PermissionCatalog.load()));
    }

    /** The decision for a caller holding {@code permissions} (catalogue codes, no PERM_ prefix) and a target role. */
    public Decision decide(Collection<String> permissions, JobRole target) {
        return decide(rules(), sensitiveRoles, permissions, target);
    }

    /** The caller's catalogue permissions (PERM_x authorities without the prefix). */
    public static Set<String> permissions(org.springframework.security.core.Authentication auth) {
        return auth.getAuthorities().stream().map(a -> a.getAuthority())
                .filter(a -> a.startsWith("PERM_")).map(a -> a.substring(5)).collect(java.util.stream.Collectors.toSet());
    }

    public boolean isSensitive(JobRole role) {
        return sensitiveRoles.contains(role.name());
    }

    /** The active rows, for the web; the sensitive flag says the role is given only through four-eyes. */
    public List<RuleView> views() {
        return rules().stream()
                .map(r -> new RuleView(r.giverPermission(), r.target().name(), r.mode().name(), isSensitive(r.target())))
                .toList();
    }

    static Decision decide(List<Rule> rules, Set<String> sensitiveRoles, Collection<String> permissions, JobRole target) {
        boolean sensitive = sensitiveRoles.contains(target.name());
        boolean give = false;
        boolean request = false;
        for (Rule r : rules) {
            if (r.target() != target || !permissions.contains(r.giverPermission())) continue;
            if (sensitive && !SENSITIVE_GIVER.equals(r.giverPermission())) continue;   // plan §3.2 rule 1
            if (r.mode() == Mode.GIVE) give = true;
            else request = true;
        }
        if (give) return sensitive ? Decision.FOUR_EYES : Decision.GIVE;
        if (request && !sensitive) return Decision.REQUEST;
        return Decision.DENIED;
    }

    /** 409 for a sensitive role asked for directly: it needs a second Admin's approval (D-224, D-440). */
    public static ApiException approvalRequired(JobRole role) {
        return new ApiException(HttpStatus.CONFLICT, "APPROVAL_REQUIRED", "The " + AssignmentService.label(role)
                + " role needs a second Administrator's approval. Give the person another role first, then ask for this one.");
    }

    private List<Rule> rules() {
        return jdbc.query("""
                        SELECT giver_permission, target_role, mode FROM role_assignment_rule WHERE active
                        ORDER BY giver_permission, target_role""",
                (rs, i) -> new Rule(rs.getString(1), JobRole.valueOf(rs.getString(2)), Mode.valueOf(rs.getString(3))));
    }
}
