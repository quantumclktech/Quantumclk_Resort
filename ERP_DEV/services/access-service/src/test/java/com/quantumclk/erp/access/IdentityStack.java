package com.quantumclk.erp.access;

import com.quantumclk.erp.access.employee.AccountJobs;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

/**
 * PostgreSQL + the fake identity provider, recording mail and fake Redis from TestSupport, shared by the
 * onboarding/account tests. Auth0 itself is covered by Auth0AdminTest (WireMock) and the I4 spike (2.0-I4).
 */
@SpringBootTest(properties = {})
@AutoConfigureMockMvc
@Import(TestSupport.class)
abstract class IdentityStack {

    static final UUID ADMIN = UUID.randomUUID();
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final FakeIdentity IDP = TestSupport.IDENTITY;
    static final RecordingMail MAIL = TestSupport.MAIL;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AccountJobs jobs;

    @BeforeEach
    void healthyFakes() {
        IDP.down = false;
        MAIL.broken = false;
    }

    static String token(List<String> roles, List<String> perms) {
        return "Bearer " + TestSupport.sign(TestSupport.claims(ADMIN, roles, perms).build());
    }

    static final String ADMIN_TOKEN = token(List.of("ADMIN"), List.of("employees.read", "employees.manage", "roles.assign", "audit.read"));

    String idpSubject(String employeeId) {
        return jdbc.queryForObject("SELECT idp_subject FROM employee WHERE id = ?::uuid", String.class, employeeId);
    }
}
