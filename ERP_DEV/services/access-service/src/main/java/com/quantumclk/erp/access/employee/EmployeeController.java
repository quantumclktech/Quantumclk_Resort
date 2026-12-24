package com.quantumclk.erp.access.employee;

import com.quantumclk.erp.access.security.StepUp;


import com.quantumclk.erp.access.employee.AuditLog.Actor;
import com.quantumclk.erp.access.employee.EmployeeService.CreateCommand;
import com.quantumclk.erp.access.membership.IdentityNumbers;
import com.quantumclk.erp.access.web.ApiException;
import com.quantumclk.erp.access.web.FieldErrorsException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Employee administration (api.md §3). Permissions come from the token; MANAGER cannot manage (D-113). */
@RestController
@RequestMapping("/api/v1/admin/employees")
public class EmployeeController {

    public record CreateRequest(
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9._-]{3,50}$", message = "3–50 letters, digits, dot, dash or underscore") String username,
            @NotBlank @Pattern(regexp = "^\\+[1-9][0-9 -]{7,18}$", message = "international format, e.g. +91 98765 43210") String mobile,
            JobRole jobRole,             // optional; a Sales Admin may only create Sales Executives (D-138)
            @NotBlank(message = "PAN is required.") @Size(max = 20) String pan,   // shape checked after normalising (D-139)
            Boolean whatsappOptIn,       // optional, default false (Jackson 3 rejects a missing primitive)
            // 2.2-R3: main department code (optional: the role's default, SALES for a Sales Executive) and extra ones.
            @Size(max = 30) String primaryDepartment,
            @Size(max = 20) List<@Size(max = 30) String> departments) { }

    public record PageView<T>(List<T> items, int page, int size, long total) {
        static <T> PageView<T> of(Page<T> p) { return new PageView<>(p.getContent(), p.getNumber(), p.getSize(), p.getTotalElements()); }
    }

    /** D-391: any subset of these; version from the last read (optimistic locking). Email and username can't change. */
    public record EditRequest(
            @NotNull Integer version,
            @Size(min = 1, max = 100) @Pattern(regexp = ".*\\S.*", message = "must not be blank") String firstName,
            @Size(min = 1, max = 100) @Pattern(regexp = ".*\\S.*", message = "must not be blank") String lastName,
            @Pattern(regexp = "^\\+[1-9][0-9 -]{7,18}$", message = "international format, e.g. +91 98765 43210") String mobile,
            Boolean whatsappOptIn,
            @Size(max = 20) String pan) { }

    public record ReasonRequest(String reason) { }
    public record StatusRequest(@NotNull Boolean active, String reason) { }
    public record RoleRequest(@NotNull JobRole role, String reason) { }
    /** 2.2-R3 plan §3.4: the full new set of departments; role only when the new main department needs another one. */
    public record AssignmentRequest(@Size(max = 30) String primaryDepartment, @Size(max = 20) List<@Size(max = 30) String> departments,
                                    JobRole role, String reason) { }

    private final EmployeeService service;
    private final AccountService accounts;
    private final EmployeeRepository employees;
    private final StepUp stepUp;
    private final AssignmentService assignments;
    private final RoleAssignmentPolicy policy;

    EmployeeController(EmployeeService service, AccountService accounts, EmployeeRepository employees, StepUp stepUp,
                       AssignmentService assignments, RoleAssignmentPolicy policy) {
        this.assignments = assignments;
        this.policy = policy;
        this.service = service;
        this.accounts = accounts;
        this.employees = employees;
        this.stepUp = stepUp;
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('PERM_employees.manage', 'PERM_employees.manage_sales')")
    ResponseEntity<EmployeeView> create(@Valid @RequestBody CreateRequest r, @RequestHeader("Idempotency-Key") UUID key,
                                        JwtAuthenticationToken auth, HttpServletRequest http) {
        // The assignable-roles table decides (2.2-R6a, D-442, D-447). A sensitive role (ADMIN) is never created directly:
        // create the person in another role, then ask a second Admin (four-eyes, D-224, plan §9 point 3).
        JobRole role = r.jobRole() == null ? JobRole.SALES_EXECUTIVE : r.jobRole();
        switch (policy.decide(permissions(auth), role)) {
            case GIVE -> { }
            case FOUR_EYES -> throw RoleAssignmentPolicy.approvalRequired(role);
            default -> throw holds(auth, "employees.manage") ? forbidden() : salesExecutivesOnly();
        }
        String pan = IdentityNumbers.normalise(IdentityNumbers.PAN, r.pan());
        String panProblem = IdentityNumbers.problem(IdentityNumbers.PAN, pan);
        if (panProblem != null) throw new FieldErrorsException(Map.of("pan", panProblem));
        var result = service.create(new CreateCommand(r.firstName(), r.lastName(), r.email(), r.username(), r.mobile(),
                role, Boolean.TRUE.equals(r.whatsappOptIn()), pan, assignments.callerProperty(auth.getToken()),
                r.primaryDepartment(), r.departments()), actor(auth, http), key);
        // 201 when the identity account is set up; 202 when it is still pending (AUTHENTICATION §10 F1/F2).
        return ResponseEntity.status(result.provisioned() ? HttpStatus.CREATED : HttpStatus.ACCEPTED).body(result.employee());
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_employees.read')")
    PageView<EmployeeView> list(@RequestParam(required = false) String status, @RequestParam(required = false) String role,
                                @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
                                @RequestParam(defaultValue = "20") int size) {
        return PageView.of(service.list(status, role, q, Math.max(page, 0), size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_employees.read')")
    EmployeeView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping("/{id}/retry-provisioning")
    @PreAuthorize("hasAnyAuthority('PERM_employees.manage', 'PERM_employees.manage_sales')")
    EmployeeView retry(@PathVariable UUID id, JwtAuthenticationToken auth, HttpServletRequest http) {
        requireManageable(auth, id);   // also 404 if unknown
        service.provision(id, actor(auth, http));
        assignments.pushScopeQuietly(id);
        return service.get(id);
    }

    @org.springframework.web.bind.annotation.PatchMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('PERM_employees.manage', 'PERM_employees.manage_sales')")
    EmployeeView edit(@PathVariable UUID id, @Valid @RequestBody EditRequest r, JwtAuthenticationToken auth, HttpServletRequest http) {
        requireManageable(auth, id);
        String pan = null;
        if (r.pan() != null) {
            pan = IdentityNumbers.normalise(IdentityNumbers.PAN, r.pan());
            String panProblem = IdentityNumbers.problem(IdentityNumbers.PAN, pan);
            if (panProblem != null) throw new FieldErrorsException(Map.of("pan", panProblem));
        }
        return assignments.withScope(accounts.edit(id, new AccountService.EditCommand(r.version(), r.firstName(), r.lastName(), r.mobile(),
                r.whatsappOptIn(), pan), actor(auth, http)));
    }

    @org.springframework.web.bind.annotation.PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyAuthority('PERM_employees.manage', 'PERM_employees.manage_sales')")
    EmployeeView status(@PathVariable UUID id, @Valid @RequestBody StatusRequest r, JwtAuthenticationToken auth, HttpServletRequest http) {
        requireManageable(auth, id);
        stepUp.require(auth.getToken());   // risky: needs an OTP from the last 5 minutes (D-191)
        return assignments.withScope(accounts.setActive(id, r.active(), r.reason(), actor(auth, http)));
    }

    @PostMapping("/{id}/reset-otp")
    @PreAuthorize("hasAnyAuthority('PERM_employees.manage', 'PERM_employees.manage_sales')")
    EmployeeView resetOtp(@PathVariable UUID id, @RequestBody(required = false) ReasonRequest r, JwtAuthenticationToken auth,
                          HttpServletRequest http) {
        requireManageable(auth, id);
        stepUp.require(auth.getToken());   // risky: needs an OTP from the last 5 minutes (D-191, D-392)
        return assignments.withScope(accounts.resetOtp(id, r == null ? null : r.reason(), actor(auth, http)));
    }

    @PostMapping("/{id}/resend-invite")
    @PreAuthorize("hasAnyAuthority('PERM_employees.manage', 'PERM_employees.manage_sales')")
    EmployeeView resend(@PathVariable UUID id, JwtAuthenticationToken auth, HttpServletRequest http) {
        requireManageable(auth, id);
        return assignments.withScope(accounts.resendInvite(id, actor(auth, http)));
    }

    @org.springframework.web.bind.annotation.PutMapping("/{id}/role")
    @PreAuthorize("hasAuthority('PERM_roles.assign')")
    EmployeeView role(@PathVariable UUID id, @Valid @RequestBody RoleRequest r, JwtAuthenticationToken auth, HttpServletRequest http) {
        // The assignable-roles table decides (D-442); a sensitive role needs four-eyes (D-440); the role must fit the main
        // department (D-425).
        switch (policy.decide(permissions(auth), r.role())) {
            case GIVE -> { }
            case FOUR_EYES -> throw RoleAssignmentPolicy.approvalRequired(r.role());
            default -> throw AssignmentService.roleNotAllowed(r.role());
        }
        service.get(id);   // 404 if unknown
        assignments.requireRoleFitsMainDepartment(id, r.role());
        stepUp.require(auth.getToken());   // risky: needs an OTP from the last 5 minutes (D-191)
        return assignments.withScope(accounts.changeRole(id, r.role(), r.reason(), actor(auth, http)));
    }

    /**
     * Change departments (2.2-R3 plan §3.4, mover rule D-226/D-425). Risky like a role change: step-up OTP (D-191, plan
     * §9 point 4). A role change inside it also needs roles.assign, checked in the service.
     */
    @org.springframework.web.bind.annotation.PutMapping("/{id}/assignment")
    @PreAuthorize("hasAuthority('PERM_employees.manage')")
    EmployeeView assignment(@PathVariable UUID id, @Valid @RequestBody AssignmentRequest r, JwtAuthenticationToken auth, HttpServletRequest http) {
        stepUp.require(auth.getToken());
        return assignments.change(id, new AssignmentService.ChangeCommand(r.primaryDepartment(), r.departments(), r.role(), r.reason()),
                actor(auth, http), permissions(auth), assignments.callerProperty(auth.getToken()));
    }

    /** The caller's catalogue permissions (PERM_x authorities without the prefix). */
    private static java.util.Set<String> permissions(JwtAuthenticationToken auth) {
        return auth.getAuthorities().stream().map(a -> a.getAuthority())
                .filter(a -> a.startsWith("PERM_")).map(a -> a.substring(5)).collect(java.util.stream.Collectors.toSet());
    }

    private static ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to do this.");
    }

    private static boolean holds(JwtAuthenticationToken auth, String permission) {
        return auth.getAuthorities().stream().anyMatch(a -> ("PERM_" + permission).equals(a.getAuthority()));
    }

    private static ApiException salesExecutivesOnly() {
        return new ApiException(HttpStatus.FORBIDDEN, "SALES_EXECUTIVES_ONLY", "You can manage Sales Executives only.");
    }

    /**
     * employees.manage acts on anyone; employees.manage_sales (a Sales Admin) only on Sales Executives (D-433). 404 for an
     * unknown employee first. The check reads the current role; a concurrent role change by an ADMIN is the only way it
     * could be stale, and the action itself is still audited.
     */
    private void requireManageable(JwtAuthenticationToken auth, UUID id) {
        EmployeeView target = service.get(id);
        if (!holds(auth, "employees.manage") && !JobRole.SALES_EXECUTIVE.name().equals(target.jobRole())) throw salesExecutivesOnly();
    }

    /** The acting employee (ERP id + username for created_by/updated_by and the audit); unknown subjects keep their sub. */
    Actor actor(JwtAuthenticationToken auth, HttpServletRequest http) {
        String sub = auth.getToken().getSubject();
        return employees.findByIdpSubject(sub)
                .map(e -> new Actor(e.getId(), e.getUsername(), http.getRemoteAddr()))
                .orElseGet(() -> new Actor(null, sub, http.getRemoteAddr()));
    }
}
