package com.quantumclk.erp.access.employee;

import java.util.EnumSet;
import java.util.Set;

/** The only Auth0 roles the ERP may assign (allow-list, AUTHENTICATION §11 / R-005). */
public enum JobRole {
    ADMIN, MANAGER, SALES_ADMIN, MEMBERSHIP, SALES_EXECUTIVE;

    /**
     * Roles an employee can be given from the ERP (2.2-R5, D-433): SALES_EXECUTIVE by any employee manager, the other two
     * only with roles.assign. ADMIN and MANAGER come from the bootstrap or Auth0 until R6's assignable-roles table (D-222).
     */
    public static final Set<JobRole> GIVEN_FROM_ERP = EnumSet.of(SALES_EXECUTIVE, SALES_ADMIN, MEMBERSHIP);
}
