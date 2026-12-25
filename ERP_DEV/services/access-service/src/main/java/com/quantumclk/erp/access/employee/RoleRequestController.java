package com.quantumclk.erp.access.employee;

import com.quantumclk.erp.access.employee.AuditLog.Actor;
import com.quantumclk.erp.access.security.StepUp;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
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
 * Role requests and four-eyes approval (2.2-R6a plan §3.3, §3.4). Asking and listing: {@code roles.request} (a Manager,
 * own requests) or {@code roles.assign} (an Admin, all). Approving and rejecting: {@code roles.assign}; approving needs a
 * step-up OTP (D-191). Cancelling: the requester only. The service enforces the rest (D-222, D-224, D-443, D-444).
 */
@RestController
public class RoleRequestController {

    record AskRequest(@NotNull JobRole toRole, @NotBlank @Size(min = 10, max = 500) String reason) { }

    record DecisionRequest(@Size(max = 500) String reason) { }

    private final RoleRequestService requests;
    private final EmployeeRepository employees;
    private final StepUp stepUp;

    RoleRequestController(RoleRequestService requests, EmployeeRepository employees, StepUp stepUp) {
        this.requests = requests;
        this.employees = employees;
        this.stepUp = stepUp;
    }

    @PostMapping("/api/v1/admin/employees/{id}/role-requests")
    @PreAuthorize("hasAnyAuthority('PERM_roles.request', 'PERM_roles.assign')")
    ResponseEntity<RoleRequestService.View> ask(@PathVariable UUID id, @Valid @RequestBody AskRequest r, JwtAuthenticationToken auth,
                                                HttpServletRequest http) {
        var view = requests.create(id, r.toRole(), r.reason(), RoleAssignmentPolicy.permissions(auth), actor(auth, http),
                () -> stepUp.require(auth.getToken()));
        return ResponseEntity.status(HttpStatus.CREATED).body(view);
    }

    @GetMapping("/api/v1/admin/role-requests")
    @PreAuthorize("hasAnyAuthority('PERM_roles.request', 'PERM_roles.assign')")
    List<RoleRequestService.View> list(@RequestParam(required = false) String status, JwtAuthenticationToken auth, HttpServletRequest http) {
        return requests.list(status, RoleAssignmentPolicy.permissions(auth).contains("roles.assign"), actor(auth, http));
    }

    @PostMapping("/api/v1/admin/role-requests/{id}/approve")
    @PreAuthorize("hasAuthority('PERM_roles.assign')")
    RoleRequestService.View approve(@PathVariable UUID id, JwtAuthenticationToken auth, HttpServletRequest http) {
        stepUp.require(auth.getToken());   // risky like a role change: OTP from the last 5 minutes (D-191, D-224)
        return requests.approve(id, RoleAssignmentPolicy.permissions(auth), actor(auth, http));
    }

    @PostMapping("/api/v1/admin/role-requests/{id}/reject")
    @PreAuthorize("hasAuthority('PERM_roles.assign')")
    RoleRequestService.View reject(@PathVariable UUID id, @Valid @RequestBody(required = false) DecisionRequest r,
                                   JwtAuthenticationToken auth, HttpServletRequest http) {
        return requests.reject(id, r == null ? null : r.reason(), actor(auth, http));
    }

    @PostMapping("/api/v1/admin/role-requests/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('PERM_roles.request', 'PERM_roles.assign')")
    RoleRequestService.View cancel(@PathVariable UUID id, JwtAuthenticationToken auth, HttpServletRequest http) {
        return requests.cancel(id, actor(auth, http));
    }

    private Actor actor(JwtAuthenticationToken auth, HttpServletRequest http) {
        String sub = auth.getToken().getSubject();
        return employees.findByIdpSubject(sub)
                .map(e -> new Actor(e.getId(), e.getUsername(), http.getRemoteAddr()))
                .orElseGet(() -> new Actor(null, sub, http.getRemoteAddr()));
    }
}
