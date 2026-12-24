package com.quantumclk.erp.access.employee;

/** The only Auth0 roles the ERP may assign (allow-list, AUTHENTICATION §11 / R-005). */
public enum JobRole {
    ADMIN, MANAGER, SALES_ADMIN, MEMBERSHIP, SALES_EXECUTIVE;

    // Who may give which of these is data, not code: role_assignment_rule (2.2-R6a, D-442, RoleAssignmentPolicy).
}
