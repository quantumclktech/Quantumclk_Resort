package com.quantumclk.erp.gateway;

import com.quantumclk.erp.security.test.EndpointRules;
import org.junit.jupiter.api.Test;

/**
 * Every endpoint has a permission check or is marked public, and nothing checks a role name (2.2-R2, D-230, D-421,
 * ADR-007 §1). Rules: erp-security-test {@link EndpointRules}.
 */
class EndpointRulesTest {

    @Test
    void everyEndpointIsCheckedWithPermissionsOnly() {
        EndpointRules.check(EndpointRules.productionClasses("com.quantumclk.erp.gateway"));
    }
}
