/**
 * Where each employee works: property, departments and employee assignments (2.2-R3, D-422; SOW §22 department-level
 * control, ERP-01 access). access_db is the source of truth; Auth0 {@code app_metadata.erp_scope} is a copy, and the
 * token carries the codes. Authorization reads the token through {@code com.quantumclk.erp.security.Scope}, never these
 * tables.
 */
package com.quantumclk.erp.access.assignment;
