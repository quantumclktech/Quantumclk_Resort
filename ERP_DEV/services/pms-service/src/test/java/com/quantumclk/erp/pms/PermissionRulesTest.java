package com.quantumclk.erp.pms;

import com.quantumclk.erp.security.test.EndpointRules;
import com.quantumclk.erp.security.test.PermissionRules;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;

import java.util.stream.Stream;

/** The permission catalogue is the contract (2.2-R4, D-427…D-431): code and catalogue agree, generated checks (D-231). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSupport.class)
class PermissionRulesTest {

    @Autowired ApplicationContext context;

    @Test
    void codeMatchesTheCatalogue() {
        PermissionRules.endpointsMatchCatalogue(EndpointRules.productionClasses("com.quantumclk.erp.pms"), "pms-service");
    }

    @TestFactory
    Stream<DynamicTest> everyGuardedEndpointRefusesAndAllows() {
        return PermissionRules.generatedChecks(context);
    }
}
