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
        IDP.failOn.clear();
        IDP.replaceStopsHalfway = false;
        MAIL.broken = false;
    }

    static String token(List<String> roles, List<String> perms) {
        return "Bearer " + TestSupport.sign(TestSupport.claims(ADMIN, roles, perms).build());
    }

    static final String ADMIN_TOKEN = token(List.of("ADMIN"), List.of("employees.read", "employees.manage", "roles.assign", "audit.read"));

    /** A token signed in as this employee (sub = their Auth0 id); {@code freshOtp} false = OTP older than the step-up window. */
    String tokenFor(String employeeId, List<String> roles, List<String> perms, boolean freshOtp) {
        var claims = TestSupport.claims(idpSubject(employeeId), roles, perms);
        if (!freshOtp) claims.claim(com.quantumclk.erp.access.security.StepUp.MFA_TIME_CLAIM, java.time.Instant.now().minusSeconds(3600).getEpochSecond());
        return "Bearer " + TestSupport.sign(claims.build());
    }

    /** An existing ACTIVE employee linked to the fake Auth0, with a primary department (as V8 would leave it). */
    String existingEmployee(String username, String role, String department) {
        UUID id = UUID.randomUUID();
        String sub = "auth0|" + id.toString().replace("-", "").substring(0, 24);
        jdbc.update("""
                INSERT INTO employee (id, idp_subject, first_name, last_name, email, username, mobile_e164, job_role, status,
                                      created_by, updated_by, created_at, updated_at)
                VALUES (?, ?, 'Test', 'Person', ?, ?, ?, ?, 'ACTIVE', gen_random_uuid(), gen_random_uuid(), now(), now())""",
                id, sub, username + "@example.test", username, "+9192" + String.format("%08d", Math.abs(username.hashCode()) % 100000000), role);
        jdbc.update("""
                INSERT INTO employee_assignment (id, employee_id, property_id, department_id, is_primary, assigned_at)
                SELECT gen_random_uuid(), ?, property_id, id, true, now() FROM department
                WHERE property_id = '00000000-0000-4000-8000-000000000001' AND code = ?""", id, department);
        IDP.roles.put(sub, new java.util.ArrayList<>(List.of(role)));
        return id.toString();
    }

    String idpSubject(String employeeId) {
        return jdbc.queryForObject("SELECT idp_subject FROM employee WHERE id = ?::uuid", String.class, employeeId);
    }
}
