package com.quantumclk.erp.access;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Workflow 1 against the fake identity provider (FakeIdentity; the Auth0 calls are covered by Auth0AdminTest), a
 * recording mail sender and real PostgreSQL (REQ-IAM-002…005, 011, 012; D-113).
 */
class EmployeeOnboardingTest extends IdentityStack {

    private ResultActions create(String body, String key, String token) throws Exception {
        return mvc.perform(post("/api/v1/admin/employees").header("Authorization", token)
                .header("Idempotency-Key", key).contentType("application/json").content(body));
    }

    private static String body(String username, String email, String mobile) {
        return """
                {"firstName":"Ravi","lastName":"Kumar","email":"%s","username":"%s","mobile":"%s","jobRole":"SALES_EXECUTIVE","whatsappOptIn":true,"pan":"%s"}"""
                .formatted(email, username, mobile, TestSupport.pan(username.toLowerCase()));
    }

    @Test
    void adminOnboardsAnEmployeeEndToEnd() throws Exception {
        String key = UUID.randomUUID().toString();
        String response = create(body("Ravi.Kumar", "Ravi.Kumar@Example.test", "+91 98765 43210"), key, ADMIN_TOKEN)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("INVITED"))
                .andExpect(jsonPath("$.email").value("ravi.kumar@example.test"))
                .andExpect(jsonPath("$.username").value("ravi.kumar"))
                .andExpect(jsonPath("$.mobile").value("+919876543210"))
                .andExpect(jsonPath("$.identityLinked").value(true))
                .andReturn().getResponse().getContentAsString();
        String id = JSON.readTree(response).get("id").asString();

        // The identity provider has the account (not yet verified) and the role (REQ-IAM-003)
        String sub = idpSubject(id);
        assertThat(sub).startsWith("auth0|");
        assertThat(IDP.users.get(sub).email()).isEqualTo("ravi.kumar@example.test");
        assertThat(IDP.users.get(sub).emailVerified()).isFalse();
        assertThat(IDP.roles.get(sub)).containsExactly("SALES_EXECUTIVE");

        // Our invite email: role, who added them, the one-time setup link, 72 h (REQ-IAM-004, 2.0 plan §2A)
        assertThat(MAIL.to("ravi.kumar@example.test")).hasSize(1);
        String text = MAIL.to("ravi.kumar@example.test").getFirst().getText();
        assertThat(text).contains("Hi Ravi", "as Sales Executive", "https://tenant.example/lo/reset?ticket=" + sub, "72 hours");

        // Same Idempotency-Key + same body → the same answer, still one employee
        create(body("Ravi.Kumar", "Ravi.Kumar@Example.test", "+91 98765 43210"), key, ADMIN_TOKEN)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employee WHERE username = 'ravi.kumar'", Integer.class)).isEqualTo(1);
        // Same key, different body → 422
        create(body("other.name", "other@example.test", "+919876500000"), key, ADMIN_TOKEN).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_MISMATCH"));
        // New key, same email → 409, and nothing created in the identity provider
        create(body("ravi.k2", "ravi.kumar@example.test", "+919876500001"), UUID.randomUUID().toString(), ADMIN_TOKEN)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("An employee with this email already exists."));

        // The employee sets the password and signs in (with the OTP) → status sync turns INVITED into ACTIVE (REQ-IAM-005)
        IDP.signIn(sub);
        jobs.sync();
        mvc.perform(get("/api/v1/admin/employees/" + id).header("Authorization", ADMIN_TOKEN)).andExpect(jsonPath("$.status").value("ACTIVE"));

        // Audit trail (REQ-IAM-012)
        assertThat(jdbc.queryForList("SELECT action FROM audit_event WHERE entity_id = ?::uuid ORDER BY occurred_at", String.class, id))
                .containsExactly("EMPLOYEE_CREATED", "EMPLOYEE_ASSIGNMENT_CHANGED", "EMPLOYEE_INVITED", "EMPLOYEE_STATUS_SYNCED");
    }

    @Test
    void invalidInputIs400WithFieldErrors() throws Exception {
        create("""
                {"firstName":"","lastName":"K","email":"not-an-email","username":"x","mobile":"98765","jobRole":"SALES_EXECUTIVE"}""",
                UUID.randomUUID().toString(), ADMIN_TOKEN)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.email").exists()).andExpect(jsonPath("$.fields.username").exists())
                .andExpect(jsonPath("$.fields.mobile").exists()).andExpect(jsonPath("$.fields.firstName").exists());
        create(body("a.b", "a@b.test", "+919800000001").replace("SALES_EXECUTIVE", "OWNER"), UUID.randomUUID().toString(), ADMIN_TOKEN)
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/admin/employees").header("Authorization", ADMIN_TOKEN).contentType("application/json")
                .content(body("c.d", "c@d.test", "+919800000002"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing header: Idempotency-Key"));
    }

    @Test
    void onlyAdminsManageEmployees() throws Exception {   // D-113
        String manager = token(List.of("MANAGER"), List.of("employees.read", "leads.read_team"));
        create(body("m.try", "m.try@example.test", "+919800000003"), UUID.randomUUID().toString(), manager)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get("/api/v1/admin/employees").header("Authorization", manager)).andExpect(status().isOk());
        String sales = token(List.of("SALES_EXECUTIVE"), List.of("leads.read_queue"));
        mvc.perform(get("/api/v1/admin/employees").header("Authorization", sales)).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employee WHERE username = 'm.try'", Integer.class)).isZero();
    }

}
