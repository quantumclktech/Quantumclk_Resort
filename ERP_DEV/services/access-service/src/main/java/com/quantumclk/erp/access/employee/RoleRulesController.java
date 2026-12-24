package com.quantumclk.erp.access.employee;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * GET /api/v1/admin/role-rules: the active rows of the assignable-roles table (2.2-R6a plan §3.3, D-442, D-447), so the
 * web offers only the roles a caller may give or request. Read-only; the server decides again on every change.
 */
@RestController
public class RoleRulesController {

    private final RoleAssignmentPolicy policy;

    RoleRulesController(RoleAssignmentPolicy policy) {
        this.policy = policy;
    }

    @GetMapping("/api/v1/admin/role-rules")
    @PreAuthorize("hasAuthority('PERM_employees.read')")
    List<RoleAssignmentPolicy.RuleView> list() {
        return policy.views();
    }
}
