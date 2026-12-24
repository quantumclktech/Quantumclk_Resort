package com.quantumclk.erp.access;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 2.2-R5 (plan §3.2, D-431…D-433): a Sales Admin (employees.manage_sales) manages Sales Executives only; an ADMIN with
 * roles.assign may give SALES_EXECUTIVE, SALES_ADMIN and MEMBERSHIP. Since R6a the assignable-roles table also lets it give
 * MANAGER, and ADMIN only through four-eyes (D-442).
 */
class SalesAdminTest extends IdentityStack {

    /** The SALES_ADMIN bundle from infra/auth0/tenant/tenant.yaml (D-431). */
    static final String SALES_ADMIN_TOKEN = token(List.of("SALES_ADMIN"), List.of("employees.manage_sales", "employees.read",
            "leads.assign", "leads.read_assigned", "leads.read_queue", "leads.read_team", "leads.reassign", "leads.report",
            "memberships.read_all", "memberships.read_own", "memberships.register", "memberships.report", "memberships.verify"));
    static final String ONLY_SALES_EXECUTIVES = "You can manage Sales Executives only.";

    private ResultActions create(String auth, String username, String role) throws Exception {
        String body = """
                {"firstName":"Tara","lastName":"Nair","email":"%s@example.test","username":"%s","mobile":"+9197%08d"%s,"pan":"%s"}"""
                .formatted(username, username, Math.abs(username.hashCode()) % 100000000,
                        role == null ? "" : ",\"jobRole\":\"" + role + "\"", TestSupport.pan(username));
        return mvc.perform(post("/api/v1/admin/employees").header("Authorization", auth)
                .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(body));
    }

    private String created(String auth, String username, String role) throws Exception {
        String r = create(auth, username, role).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    private int version(String id) throws Exception {
        String r = mvc.perform(get("/api/v1/admin/employees/" + id).header("Authorization", ADMIN_TOKEN)).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("version").asInt();
    }

    @Test
    void aSalesAdminManagesSalesExecutives() throws Exception {
        String id = created(SALES_ADMIN_TOKEN, "sa.exec1", null);
        mvc.perform(get("/api/v1/admin/employees/" + id).header("Authorization", SALES_ADMIN_TOKEN))
                .andExpect(jsonPath("$.jobRole").value("SALES_EXECUTIVE")).andExpect(jsonPath("$.departments[0]").value("SALES"));
        assertThat(IDP.roles.get(idpSubject(id))).containsExactly("SALES_EXECUTIVE");

        mvc.perform(patch("/api/v1/admin/employees/" + id).header("Authorization", SALES_ADMIN_TOKEN).contentType("application/json")
                .content("{\"version\":" + version(id) + ",\"firstName\":\"Tarini\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Tarini"));
        mvc.perform(post("/api/v1/admin/employees/" + id + "/resend-invite").header("Authorization", SALES_ADMIN_TOKEN)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/employees/" + id + "/retry-provisioning").header("Authorization", SALES_ADMIN_TOKEN)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/employees/" + id + "/reset-otp").header("Authorization", SALES_ADMIN_TOKEN)
                .contentType("application/json").content("{\"reason\":\"Lost phone\"}")).andExpect(status().isOk());
        mvc.perform(patch("/api/v1/admin/employees/" + id + "/status").header("Authorization", SALES_ADMIN_TOKEN)
                .contentType("application/json").content("{\"active\":false,\"reason\":\"Left\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISABLED"));
    }

    @Test
    void aSalesAdminGets403ForAnyoneElseAndNothingChanges() throws Exception {
        String member = created(ADMIN_TOKEN, "sa.target.mem", "MEMBERSHIP");
        String salesAdmin = created(ADMIN_TOKEN, "sa.target.sa", "SALES_ADMIN");
        for (String id : List.of(member, salesAdmin)) {
            String sub = idpSubject(id);
            IDP.loggedOut.clear();
            mvc.perform(patch("/api/v1/admin/employees/" + id).header("Authorization", SALES_ADMIN_TOKEN).contentType("application/json")
                    .content("{\"version\":" + version(id) + ",\"firstName\":\"X\"}"))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value(ONLY_SALES_EXECUTIVES));
            mvc.perform(patch("/api/v1/admin/employees/" + id + "/status").header("Authorization", SALES_ADMIN_TOKEN)
                    .contentType("application/json").content("{\"active\":false,\"reason\":\"x\"}"))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value(ONLY_SALES_EXECUTIVES));
            mvc.perform(post("/api/v1/admin/employees/" + id + "/reset-otp").header("Authorization", SALES_ADMIN_TOKEN)
                    .contentType("application/json").content("{\"reason\":\"x\"}"))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value(ONLY_SALES_EXECUTIVES));
            mvc.perform(post("/api/v1/admin/employees/" + id + "/resend-invite").header("Authorization", SALES_ADMIN_TOKEN))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value(ONLY_SALES_EXECUTIVES));
            mvc.perform(post("/api/v1/admin/employees/" + id + "/retry-provisioning").header("Authorization", SALES_ADMIN_TOKEN))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value(ONLY_SALES_EXECUTIVES));
            assertThat(IDP.users.get(sub).enabled()).isTrue();
            assertThat(IDP.loggedOut).doesNotContain(sub);
            mvc.perform(get("/api/v1/admin/employees/" + id).header("Authorization", ADMIN_TOKEN))
                    .andExpect(jsonPath("$.firstName").value("Tara")).andExpect(jsonPath("$.status").value("INVITED"));
        }
    }

    @Test
    void aSalesAdminCreatesOnlySalesExecutivesAndChangesNoRolesOrDepartments() throws Exception {
        for (String role : List.of("MEMBERSHIP", "SALES_ADMIN", "ADMIN")) {
            create(SALES_ADMIN_TOKEN, "sa.no." + role.toLowerCase(), role)
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value(ONLY_SALES_EXECUTIVES));
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employee WHERE username LIKE 'sa.no.%'", Integer.class)).isZero();

        String id = created(SALES_ADMIN_TOKEN, "sa.exec2", "SALES_EXECUTIVE");
        mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", SALES_ADMIN_TOKEN)
                .contentType("application/json").content("{\"role\":\"SALES_ADMIN\",\"reason\":\"x\"}")).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/admin/employees/" + id + "/assignment").header("Authorization", SALES_ADMIN_TOKEN)
                .contentType("application/json").content("{\"primaryDepartment\":\"SALES\",\"departments\":[\"MEMBERSHIP\"],\"reason\":\"x\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void anAdminGivesTheThreeErpRolesWithTheirDefaultDepartments() throws Exception {
        String sa = created(ADMIN_TOKEN, "ad.sa", "SALES_ADMIN");
        mvc.perform(get("/api/v1/admin/employees/" + sa).header("Authorization", ADMIN_TOKEN))
                .andExpect(jsonPath("$.jobRole").value("SALES_ADMIN")).andExpect(jsonPath("$.departments[0]").value("SALES"));
        assertThat(IDP.roles.get(idpSubject(sa))).containsExactly("SALES_ADMIN");
        assertThat(MAIL.to("ad.sa@example.test").getLast().getText()).contains("Sales Admin");

        String mem = created(ADMIN_TOKEN, "ad.mem", "MEMBERSHIP");
        mvc.perform(get("/api/v1/admin/employees/" + mem).header("Authorization", ADMIN_TOKEN))
                .andExpect(jsonPath("$.jobRole").value("MEMBERSHIP")).andExpect(jsonPath("$.departments[0]").value("MEMBERSHIP"));
        assertThat(IDP.roles.get(idpSubject(mem))).containsExactly("MEMBERSHIP");
        assertThat(MAIL.to("ad.mem@example.test").getLast().getText()).contains("Membership");
    }

    @Test
    void givingSalesAdminOrMembershipNeedsRolesAssign() throws Exception {
        String noAssign = token(List.of("ADMIN"), List.of("employees.read", "employees.manage"));
        for (String role : List.of("SALES_ADMIN", "MEMBERSHIP")) {
            create(noAssign, "na." + role.toLowerCase(), role).andExpect(status().isForbidden());
        }
        created(noAssign, "na.exec", "SALES_EXECUTIVE");
    }

    @Test
    void roleChangesStayInsideTheMainDepartment() throws Exception {   // mover rule D-425 for the new roles
        String id = created(ADMIN_TOKEN, "rc.exec", null);
        mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"role\":\"SALES_ADMIN\",\"reason\":\"Promoted\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.jobRole").value("SALES_ADMIN"));
        assertThat(IDP.roles.get(idpSubject(id))).containsExactly("SALES_ADMIN");
        // MEMBERSHIP doesn't fit the main department SALES: it goes through a department change that carries the role.
        mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"role\":\"MEMBERSHIP\",\"reason\":\"x\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROLE_NOT_ALLOWED_IN_DEPARTMENT"));
        mvc.perform(put("/api/v1/admin/employees/" + id + "/assignment").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"primaryDepartment\":\"MEMBERSHIP\",\"role\":\"MEMBERSHIP\",\"reason\":\"Moved to the desk\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.jobRole").value("MEMBERSHIP"))
                .andExpect(jsonPath("$.departments[0]").value("MEMBERSHIP"));
        assertThat(IDP.roles.get(idpSubject(id))).containsExactly("MEMBERSHIP");
        // R6a (D-442): ADMIN only through four-eyes; MANAGER doesn't fit the main department MEMBERSHIP.
        mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"role\":\"ADMIN\",\"reason\":\"x\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPROVAL_REQUIRED"));
        mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"role\":\"MANAGER\",\"reason\":\"x\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROLE_NOT_ALLOWED_IN_DEPARTMENT"));
    }
}
