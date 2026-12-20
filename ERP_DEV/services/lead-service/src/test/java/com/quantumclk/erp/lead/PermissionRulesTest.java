package com.quantumclk.erp.lead;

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
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.util.stream.Stream;

/**
 * The permission catalogue is the contract (2.2-R4, D-427…D-430): every PERM_ code in this service's code is in the
 * catalogue and ENFORCED here, every code the catalogue says this service enforces is used, and every guarded
 * endpoint refuses a caller without its permission and lets a caller with only that permission past the check
 * (generated, D-231). Rules: erp-security-test {@link PermissionRules}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSupport.class)
class PermissionRulesTest {

    @Autowired ApplicationContext context;
    @MockitoBean JavaMailSender mail;

    @Test
    void codeMatchesTheCatalogue() {
        PermissionRules.endpointsMatchCatalogue(EndpointRules.productionClasses("com.quantumclk.erp.lead"), "lead-service");
    }

    @TestFactory
    Stream<DynamicTest> everyGuardedEndpointRefusesAndAllows() {
        return PermissionRules.generatedChecks(context);
    }
}
