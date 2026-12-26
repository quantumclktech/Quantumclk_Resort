package com.quantumclk.erp.access.employee;

import com.quantumclk.erp.access.employee.AuditLog.Actor;
import com.quantumclk.erp.access.security.StepUp;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Temporary grants (2.2-R6b plan §3.8; D-453, D-454). Giving, approving, rejecting, cancelling and revoking need
 * {@code grants.manage} (ADMIN, sensitive); giving, approving and revoking also a step-up OTP (D-191). The staff page's
 * list needs only {@code employees.read}: who has temporary access is visible, changing it is not. The rules are in
 * {@link GrantService}.
 */
@RestController
public class GrantController {

    record GiveRequest(@NotBlank @Size(max = 64) String permission, @NotNull @Min(1) Integer hours,
                       @NotBlank @Size(min = 10, max = 500) String reason) { }

    record ReasonRequest(@Size(max = 500) String reason) { }

    private final GrantService grants;
    private final EmployeeRepository employees;
    private final StepUp stepUp;

    GrantController(GrantService grants, EmployeeRepository employees, StepUp stepUp) {
        this.grants = grants;
        this.employees = employees;
        this.stepUp = stepUp;
    }

    @PostMapping("/api/v1/admin/employees/{id}/grants")
    @PreAuthorize("hasAuthority('PERM_grants.manage')")
    ResponseEntity<GrantService.View> give(@PathVariable UUID id, @Valid @RequestBody GiveRequest r, JwtAuthenticationToken auth,
                                           HttpServletRequest http) {
        stepUp.require(auth.getToken());
        var view = grants.give(id, r.permission(), r.hours(), r.reason(), RoleAssignmentPolicy.permissions(auth), actor(auth, http));
        return ResponseEntity.status(HttpStatus.CREATED).body(view);
    }

    @GetMapping("/api/v1/admin/grants")
    @PreAuthorize("hasAuthority('PERM_grants.manage')")
    List<GrantService.View> list(@RequestParam(required = false) String status) {
        return grants.list(status);
    }

    @GetMapping("/api/v1/admin/employees/{id}/grants")
    @PreAuthorize("hasAuthority('PERM_employees.read')")
    List<GrantService.View> forEmployee(@PathVariable UUID id) {
        return grants.forEmployee(id);
    }

    @PostMapping("/api/v1/admin/grants/{id}/approve")
    @PreAuthorize("hasAuthority('PERM_grants.manage')")
    GrantService.View approve(@PathVariable UUID id, JwtAuthenticationToken auth, HttpServletRequest http) {
        stepUp.require(auth.getToken());
        return grants.approve(id, RoleAssignmentPolicy.permissions(auth), actor(auth, http));
    }

    @PostMapping("/api/v1/admin/grants/{id}/reject")
    @PreAuthorize("hasAuthority('PERM_grants.manage')")
    GrantService.View reject(@PathVariable UUID id, @Valid @RequestBody(required = false) ReasonRequest r, JwtAuthenticationToken auth,
                             HttpServletRequest http) {
        return grants.reject(id, r == null ? null : r.reason(), actor(auth, http));
    }

    @PostMapping("/api/v1/admin/grants/{id}/cancel")
    @PreAuthorize("hasAuthority('PERM_grants.manage')")
    GrantService.View cancel(@PathVariable UUID id, JwtAuthenticationToken auth, HttpServletRequest http) {
        return grants.cancel(id, actor(auth, http));
    }

    @PostMapping("/api/v1/admin/grants/{id}/revoke")
    @PreAuthorize("hasAuthority('PERM_grants.manage')")
    GrantService.View revoke(@PathVariable UUID id, @Valid @RequestBody(required = false) ReasonRequest r, JwtAuthenticationToken auth,
                             HttpServletRequest http) {
        stepUp.require(auth.getToken());
        return grants.revoke(id, r == null ? null : r.reason(), actor(auth, http));
    }

    private Actor actor(JwtAuthenticationToken auth, HttpServletRequest http) {
        String sub = auth.getToken().getSubject();
        return employees.findByIdpSubject(sub)
                .map(e -> new Actor(e.getId(), e.getUsername(), http.getRemoteAddr()))
                .orElseGet(() -> new Actor(null, sub, http.getRemoteAddr()));
    }
}
