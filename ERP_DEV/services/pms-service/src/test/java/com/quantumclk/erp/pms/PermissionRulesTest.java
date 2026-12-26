package com.quantumclk.erp.pms;

import com.quantumclk.erp.security.test.EndpointRules;
import com.quantumclk.erp.security.test.PermissionRules;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/** The permission catalogue is the contract (2.2-R4, D-427…D-431): code and catalogue agree, generated checks (D-231). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSupport.class)
class PermissionRulesTest {

    @Test
    void codeMatchesTheCatalogue() {
        PermissionRules.endpointsMatchCatalogue(EndpointRules.productionClasses("com.quantumclk.erp.pms"), "pms-service");
    }

    // The generated denied/allowed checks (PermissionRules.generatedChecks) need at least one guarded endpoint; they are
    // added with the first room endpoints in 2.3-M2 slice 2.
}
