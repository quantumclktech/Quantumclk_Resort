package com.quantumclk.erp.access;

import com.quantumclk.erp.access.employee.AccountJobs;
import com.quantumclk.erp.access.employee.EmployeeRepository;
import com.quantumclk.erp.access.identity.IdentityAdmin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** AUTHENTICATION §10 F1–F4 and the first-ADMIN bootstrap (access-service README), with the fake identity provider. */
@SpringBootTest(properties = {
        "BOOTSTRAP_ADMIN_EMAIL=Owner@Example.test", "BOOTSTRAP_ADMIN_USERNAME=owner",
        "BOOTSTRAP_ADMIN_FIRST_NAME=Resort", "BOOTSTRAP_ADMIN_LAST_NAME=Owner", "BOOTSTRAP_ADMIN_MOBILE=+919800000010"})
@AutoConfigureMockMvc
@Import(TestSupport.class)
class ProvisioningFailureTest {

    static final UUID ADMIN = UUID.randomUUID();
    static final FakeIdentity kc = TestSupport.IDENTITY;
    static final RecordingMail mail = TestSupport.MAIL;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EmployeeRepository employees;
    @Autowired AccountJobs jobs;

    @BeforeEach
    void healthyFakes() { kc.down = false; mail.broken = false; }

    private ResultActions create(String username, String email) throws Exception {
        String token = TestSupport.sign(TestSupport.claims(ADMIN, List.of("ADMIN"), List.of("employees.manage", "employees.read")).build());
        return mvc.perform(post("/api/v1/admin/employees").header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
                .content("""
                        {"firstName":"Test","lastName":"Person","email":"%s","username":"%s","mobile":"+91 98000 %05d","jobRole":"SALES_EXECUTIVE","pan":"%s"}"""
                        .formatted(email, username, Math.abs(username.hashCode()) % 100000, TestSupport.pan(username))));
    }

    private String dbStatus(String username) {
        return jdbc.queryForObject("SELECT status FROM employee WHERE username = ?", String.class, username);
    }

    @Test
    void bootstrapInvitedTheFirstAdminThroughTheNormalFlow() {
        assertThat(dbStatus("owner")).isEqualTo("INVITED");
        assertThat(jdbc.queryForObject("SELECT email FROM employee WHERE username = 'owner'", String.class)).isEqualTo("owner@example.test");
        String sub = jdbc.queryForObject("SELECT idp_subject FROM employee WHERE username = 'owner'", String.class);
        assertThat(kc.roles.get(sub)).containsExactly("ADMIN");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_event WHERE actor_label = 'SYSTEM_BOOTSTRAP'", Integer.class)).isGreaterThan(0);
        jobs.bootstrapFirstAdmin(); // a restart must not create a second admin
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employee WHERE job_role = 'ADMIN'", Integer.class)).isEqualTo(1);
    }

    @Test
    void f1IdentityProviderDownGives202AndTheJobFinishesLater() throws Exception {
        kc.down = true;
        create("f1.user", "f1@example.test").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING_PROVISIONING"))
                .andExpect(jsonPath("$.statusReason").value("Identity system unavailable; retrying automatically"));
        kc.down = false;
        jobs.sync();
        assertThat(dbStatus("f1.user")).isEqualTo("INVITED");
    }

    @Test
    void f2ConflictAdoptsOnlyOurOwnEarlierAttempt() throws Exception {
        String earlier = kc.createUser(new IdentityAdmin.NewUser("f2.mine@example.test", "A", "B"));
        create("f2.mine", "f2.mine@example.test").andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT idp_subject FROM employee WHERE username = 'f2.mine'", String.class)).isEqualTo(earlier);

        // An account with this email that another employee is already linked to is never adopted.
        create("f2.first", "f2.shared@example.test").andExpect(status().isCreated());
        jdbc.update("UPDATE employee SET email = 'f2.moved@example.test' WHERE username = 'f2.first'");
        create("f2.taken", "f2.shared@example.test").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.statusReason").value("Email already exists in the identity system"))
                .andExpect(jsonPath("$.identityLinked").value(false));
    }

    @Test
    void f4EmailFailureIsVisibleAndRetryable() throws Exception {
        mail.broken = true;
        String id = com.jayway.jsonpath.JsonPath.read(create("f4.user", "f4@example.test")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("INVITE_EMAIL_FAILED"))
                .andReturn().getResponse().getContentAsString(), "$.id");
        mail.broken = false;
        String token = TestSupport.sign(TestSupport.claims(ADMIN, List.of("ADMIN"), List.of("employees.manage", "employees.read")).build());
        mvc.perform(post("/api/v1/admin/employees/" + id + "/retry-provisioning").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INVITED"));
    }

    private String adminToken(UUID sub) {
        return adminToken(sub.toString());
    }

    private String adminToken(String sub) {
        return "Bearer " + TestSupport.sign(TestSupport.claims(sub, List.of("ADMIN"), List.of("employees.manage", "employees.read", "roles.assign")).build());
    }

    private String idOf(String username) {
        return jdbc.queryForObject("SELECT id::text FROM employee WHERE username = ?", String.class, username);
    }

    @Test
    void theLastActiveAdminCannotBeDeactivatedOrDemoted() throws Exception {
        String owner = idOf("owner");   // the only ADMIN in this context (bootstrap)
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/admin/employees/" + owner + "/status")
                        .header("Authorization", adminToken(UUID.randomUUID())).contentType("application/json")
                        .content("{\"active\":false,\"reason\":\"test\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("This is the last active administrator; add another one first."));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/admin/employees/" + owner + "/role")
                        .header("Authorization", adminToken(UUID.randomUUID())).contentType("application/json")
                        .content("{\"role\":\"SALES_EXECUTIVE\",\"reason\":\"test\"}"))
                .andExpect(status().isConflict());
        assertThat(dbStatus("owner")).isEqualTo("INVITED");
    }

    @Test
    void anAdminCannotDeactivateThemselves() throws Exception {
        String ownerSub = jdbc.queryForObject("SELECT idp_subject FROM employee WHERE username = 'owner'", String.class);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/admin/employees/" + idOf("owner") + "/status")
                        .header("Authorization", adminToken(ownerSub)).contentType("application/json")
                        .content("{\"active\":false,\"reason\":\"test\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("You can't deactivate your own account."));
    }

    @Test
    void identityProviderDownOnDeactivateChangesNothing() throws Exception {
        create("down.user", "down.user@example.test").andExpect(status().isCreated());
        kc.down = true;
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/admin/employees/" + idOf("down.user") + "/status")
                        .header("Authorization", adminToken(UUID.randomUUID())).contentType("application/json")
                        .content("{\"active\":false,\"reason\":\"test\"}"))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("UPSTREAM_FAILED"));
        assertThat(dbStatus("down.user")).isEqualTo("INVITED");
    }

    @Test
    void failedResendKeepsTheFailedStatus() throws Exception {
        create("resend.fail", "resend.fail@example.test").andExpect(status().isCreated());
        mail.broken = true;
        mvc.perform(post("/api/v1/admin/employees/" + idOf("resend.fail") + "/resend-invite").header("Authorization", adminToken(UUID.randomUUID())))
                .andExpect(status().isBadGateway());
        assertThat(dbStatus("resend.fail")).isEqualTo("INVITE_EMAIL_FAILED"); // not rolled back with the error
    }
}
