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
            Boolean whatsappOptIn) { }   // optional, default false (Jackson 3 rejects a missing primitive)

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

    private final EmployeeService service;
    private final AccountService accounts;
    private final EmployeeRepository employees;
    private final StepUp stepUp;

    EmployeeController(EmployeeService service, AccountService accounts, EmployeeRepository employees, StepUp stepUp) {
        this.service = service;
        this.accounts = accounts;
        this.employees = employees;
        this.stepUp = stepUp;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PERM_employees.manage')")
    ResponseEntity<EmployeeView> create(@Valid @RequestBody CreateRequest r, @RequestHeader("Idempotency-Key") UUID key,
                                        JwtAuthenticationToken auth, HttpServletRequest http) {
        // D-138: staff created through the API are Sales Executives only. The bootstrap ADMIN goes through the
        // service directly (AccountJobs), not this endpoint.
        if (r.jobRole() != null && r.jobRole() != JobRole.SALES_EXECUTIVE)
            throw new FieldErrorsException(Map.of("jobRole", "Only Sales Executive accounts can be created."));
        String pan = IdentityNumbers.normalise(IdentityNumbers.PAN, r.pan());
        String panProblem = IdentityNumbers.problem(IdentityNumbers.PAN, pan);
        if (panProblem != null) throw new FieldErrorsException(Map.of("pan", panProblem));
        var result = service.create(new CreateCommand(r.firstName(), r.lastName(), r.email(), r.username(), r.mobile(),
                JobRole.SALES_EXECUTIVE, Boolean.TRUE.equals(r.whatsappOptIn()), pan), actor(auth, http), key);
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
    @PreAuthorize("hasAuthority('PERM_employees.manage')")
    EmployeeView retry(@PathVariable UUID id, JwtAuthenticationToken auth, HttpServletRequest http) {
        service.get(id); // 404 if unknown
        service.provision(id, actor(auth, http));
        return service.get(id);
    }

    @org.springframework.web.bind.annotation.PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_employees.manage')")
    EmployeeView edit(@PathVariable UUID id, @Valid @RequestBody EditRequest r, JwtAuthenticationToken auth, HttpServletRequest http) {
        String pan = null;
        if (r.pan() != null) {
            pan = IdentityNumbers.normalise(IdentityNumbers.PAN, r.pan());
            String panProblem = IdentityNumbers.problem(IdentityNumbers.PAN, pan);
            if (panProblem != null) throw new FieldErrorsException(Map.of("pan", panProblem));
        }
        return accounts.edit(id, new AccountService.EditCommand(r.version(), r.firstName(), r.lastName(), r.mobile(),
                r.whatsappOptIn(), pan), actor(auth, http));
    }

    @org.springframework.web.bind.annotation.PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('PERM_employees.manage')")
    EmployeeView status(@PathVariable UUID id, @Valid @RequestBody StatusRequest r, JwtAuthenticationToken auth, HttpServletRequest http) {
        stepUp.require(auth.getToken());   // risky: needs an OTP from the last 5 minutes (D-191)
        return accounts.setActive(id, r.active(), r.reason(), actor(auth, http));
    }

    @PostMapping("/{id}/reset-otp")
    @PreAuthorize("hasAuthority('PERM_employees.manage')")
    EmployeeView resetOtp(@PathVariable UUID id, @RequestBody(required = false) ReasonRequest r, JwtAuthenticationToken auth,
                          HttpServletRequest http) {
        stepUp.require(auth.getToken());   // risky: needs an OTP from the last 5 minutes (D-191, D-392)
        return accounts.resetOtp(id, r == null ? null : r.reason(), actor(auth, http));
    }

    @PostMapping("/{id}/resend-invite")
    @PreAuthorize("hasAuthority('PERM_employees.manage')")
    EmployeeView resend(@PathVariable UUID id, JwtAuthenticationToken auth, HttpServletRequest http) {
        return accounts.resendInvite(id, actor(auth, http));
    }

    @org.springframework.web.bind.annotation.PutMapping("/{id}/role")
    @PreAuthorize("hasAuthority('PERM_roles.assign')")
    EmployeeView role(@PathVariable UUID id, @Valid @RequestBody RoleRequest r, JwtAuthenticationToken auth, HttpServletRequest http) {
        // D-138: no promotions to Manager or Administrator from the ERP; moving someone to Sales Executive is allowed.
        if (r.role() != JobRole.SALES_EXECUTIVE)
            throw new ApiException(HttpStatus.FORBIDDEN, "ROLE_NOT_ALLOWED", "Employees can only be given the Sales Executive role.");
        stepUp.require(auth.getToken());   // risky: needs an OTP from the last 5 minutes (D-191)
        return accounts.changeRole(id, r.role(), r.reason(), actor(auth, http));
    }

    /** The acting employee (ERP id + username for created_by/updated_by and the audit); unknown subjects keep their sub. */
    Actor actor(JwtAuthenticationToken auth, HttpServletRequest http) {
        String sub = auth.getToken().getSubject();
        return employees.findByIdpSubject(sub)
                .map(e -> new Actor(e.getId(), e.getUsername(), http.getRemoteAddr()))
                .orElseGet(() -> new Actor(null, sub, http.getRemoteAddr()));
    }
}
