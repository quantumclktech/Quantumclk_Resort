package com.quantumclk.erp.access.web;

import com.quantumclk.erp.security.PermissionCatalog;
import com.quantumclk.erp.security.Scope;
import org.springframework.security.access.prepost.PreAuthorize;
import com.quantumclk.erp.access.employee.Employee;
import com.quantumclk.erp.access.employee.EmployeeRepository;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** GET /api/v1/me: own profile + roles + permissions + modules the menu may show (api.md §3). */
@RestController
public class MeController {

    private final EmployeeRepository employees;

    MeController(EmployeeRepository employees) {
        this.employees = employees;
    }

    public record Profile(UUID id, String firstName, String lastName, String email, String username, String jobRole, String status) {
        static Profile of(Employee e) {
            return new Profile(e.getId(), e.getFirstName(), e.getLastName(), e.getEmail(), e.getUsername(), e.getJobRole(), e.getStatus());
        }
    }

    /** What the backend enforces: read from the token, not access_db (2.2-R3 plan §3.5). Empty when the token has no scope. */
    public record MeScope(String property, List<String> departments) {
        static MeScope of(Scope s) { return new MeScope(s.property(), List.copyOf(s.departments())); }
    }

    /** employee is null when a signed-in user has no ERP record yet (e.g. created outside the ERP). */
    public record Me(Profile employee, List<String> roles, List<String> permissions, List<String> modules, MeScope scope) { }

    @PreAuthorize("isAuthenticated()")   // own data of the signed-in caller; any valid token of this chain (D-421)
    @GetMapping("/api/v1/me")
    Me me(JwtAuthenticationToken auth) {
        List<String> roles = strip(auth, "ROLE_");
        List<String> permissions = strip(auth, "PERM_");
        Profile profile = employees.findByIdpSubject(auth.getToken().getSubject()).map(Profile::of).orElse(null);
        return new Me(profile, roles, permissions, modules(roles, permissions), MeScope.of(Scope.of(auth.getToken())));
    }

    // Cosmetic only: the backend still checks every request (AUTHENTICATION §5 step 6).
    // The menu rules live in the permission catalogue (erp-security erp/permission-catalog.json, 2.2-R4, D-429):
    // dashboard and leads are hidden for Sales Performance holders (D-137), a Sales Executive gets memberships only
    // (D-135). Decided from permissions, never role names (ADR-007, D-420); roles stay a parameter so tests can show it.
    static List<String> modules(List<String> roles, List<String> permissions) {
        return PermissionCatalog.load().modulesFor(permissions);
    }

    private static List<String> strip(JwtAuthenticationToken auth, String prefix) {
        return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith(prefix)).map(a -> a.substring(prefix.length())).sorted().toList();
    }

}
