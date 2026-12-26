package com.quantumclk.erp.pms;

import com.quantumclk.erp.security.test.EndpointRules;
import org.junit.jupiter.api.Test;

/** Every endpoint has a permission check or is marked public; no role-name checks (2.2-R2, D-230, D-421). */
class EndpointRulesTest {

    @Test
    void everyEndpointIsCheckedWithPermissionsOnly() {
        EndpointRules.check(EndpointRules.productionClasses("com.quantumclk.erp.pms"));
    }
}
