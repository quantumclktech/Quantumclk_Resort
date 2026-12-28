package com.quantumclk.erp.access;

import com.quantumclk.erp.access.assignment.Property;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 2.2-R6a slice 2 (plan §3.2, D-442, D-447): the assignable-roles table decides who gives which role on create, role
 * change and department change. ADMIN is sensitive (D-440): never given directly, only through four-eyes (slice 3).
 */
class RoleRulesTest extends IdentityStack {

    static final String SALES_ADMIN_TOKEN = token(List.of("SALES_ADMIN"), List.of("employees.manage_sales", "employees.read"));

    private ResultActions create(String auth, String username, String role) throws Exception {
        String body = """
                {"firstName":"Rule","lastName":"Test","email":"%s@example.test","username":"%s","mobile":"+9194%08d"%s,"pan":"%s"}"""
                .formatted(username, username, Math.abs(username.hashCode()) % 100000000,
                        role == null ? "" : ",\"jobRole\":\"" + role + "\"", TestSupport.pan(username));
        return mvc.perform(post("/api/v1/admin/employees").header("Authorization", auth)
                .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(body));
    }

    private ResultActions role(String id, String role) throws Exception {
        return mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"role\":\"" + role + "\",\"reason\":\"Rule test\"}"));
    }

    private ResultActions move(String id, String department, String role) throws Exception {
        return mvc.perform(put("/api/v1/admin/employees/" + id + "/assignment").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"primaryDepartment\":\"" + department + "\",\"role\":\"" + role
                        + "\",\"reason\":\"Rule test\"}"));
    }

    private String jobRole(String id) {
        return jdbc.queryForObject("SELECT job_role FROM employee WHERE id = ?::uuid", String.class, id);
    }

    /** An existing ACTIVE employee linked to the fake Auth0, with a primary department (as in AssignmentTest). */
    private String existing(String username, String role, String department) {
        UUID id = UUID.randomUUID();
        String sub = "auth0|" + id.toString().replace("-", "").substring(0, 24);
        jdbc.update("""
                INSERT INTO employee (id, idp_subject, first_name, last_name, email, username, mobile_e164, job_role, status,
                                      created_by, updated_by, created_at, updated_at)
                VALUES (?, ?, 'Rule', 'Hand', ?, ?, ?, ?, 'ACTIVE', gen_random_uuid(), gen_random_uuid(), now(), now())""",
                id, sub, username + "@example.test", username, "+9193" + String.format("%08d", Math.abs(username.hashCode()) % 100000000), role);
        jdbc.update("""
                INSERT INTO employee_assignment (id, employee_id, property_id, department_id, is_primary, assigned_at)
                SELECT gen_random_uuid(), ?, property_id, id, true, now() FROM department WHERE property_id = ? AND code = ?""",
                id, Property.GHR_ID, department);
        IDP.roles.put(sub, new java.util.ArrayList<>(List.of(role)));
        return id.toString();
    }

    @Test
    void theTableIsReadableWithEmployeesRead() throws Exception {
        mvc.perform(get("/api/v1/admin/role-rules").header("Authorization", SALES_ADMIN_TOKEN)).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(12)))   // + roles.assign GIVE HOUSEKEEPING_SUPERVISOR, HOUSEKEEPER (2.3-M5, D-481)
                .andExpect(jsonPath("$[?(@.giverPermission == 'roles.assign' && @.targetRole == 'ADMIN')].sensitive").value(true))
                .andExpect(jsonPath("$[?(@.giverPermission == 'roles.request' && @.targetRole == 'MEMBERSHIP')].mode").value("REQUEST"));
        mvc.perform(get("/api/v1/admin/role-rules").header("Authorization", token(List.of("SALES_EXECUTIVE"), List.of("leads.claim"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void anAdminGivesManagerThroughADepartmentMove() throws Exception {   // D-442: MANAGER can now be given from the ERP
        String id = existing("rr.to.manager", "SALES_EXECUTIVE", "SALES");
        move(id, "ADMIN", "MANAGER").andExpect(status().isOk()).andExpect(jsonPath("$.jobRole").value("MANAGER"));
        assertThat(IDP.roles.get(idpSubject(id))).containsExactly("MANAGER");
    }

    @Test
    void anAdminCreatesAManagerDirectly() throws Exception {
        create(ADMIN_TOKEN, "rr.new.manager", "MANAGER").andExpect(status().isCreated())
                .andExpect(jsonPath("$.jobRole").value("MANAGER")).andExpect(jsonPath("$.departments[0]").value("ADMIN"));
    }

    @Test
    void theAdminRoleIsNeverGivenDirectly() throws Exception {   // D-440, D-442: four-eyes only (requests come in slice 3)
        String manager = existing("rr.mgr.up", "MANAGER", "ADMIN");
        role(manager, "ADMIN").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPROVAL_REQUIRED"));
        String exec = existing("rr.exec.up", "SALES_EXECUTIVE", "SALES");
        move(exec, "ADMIN", "ADMIN").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPROVAL_REQUIRED"));
        create(ADMIN_TOKEN, "rr.new.admin", "ADMIN").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPROVAL_REQUIRED"));
        assertThat(jobRole(manager)).isEqualTo("MANAGER");
        assertThat(jobRole(exec)).isEqualTo("SALES_EXECUTIVE");
        assertThat(IDP.roles.get(idpSubject(manager))).containsExactly("MANAGER");
    }

    @Test
    void anAdminCanBeLoweredToManagerWhileAnotherAdminRemains() throws Exception {   // lowering needs no four-eyes (plan §3.4)
        existing("rr.admin.stays", "ADMIN", "ADMIN");   // the other admin: made here, not left by another test (order dependency fixed 2.3-M5)
        String admin = existing("rr.admin.down", "ADMIN", "ADMIN");
        role(admin, "MANAGER").andExpect(status().isOk()).andExpect(jsonPath("$.jobRole").value("MANAGER"));
        assertThat(IDP.roles.get(idpSubject(admin))).containsExactly("MANAGER");
    }

    @Test
    void aSalesAdminStillCreatesSalesExecutivesOnly() throws Exception {   // D-433 through the table
        create(SALES_ADMIN_TOKEN, "rr.sa.exec", null).andExpect(status().isCreated());
        for (String r : List.of("MEMBERSHIP", "MANAGER", "ADMIN"))
            create(SALES_ADMIN_TOKEN, "rr.sa." + r.toLowerCase(), r).andExpect(status().isForbidden());
    }

    @Test
    void theTableDecidesAnInactiveRowTakesTheRightAway() throws Exception {   // D-222: rules are data, not code
        jdbc.update("UPDATE role_assignment_rule SET active = false WHERE giver_permission = 'employees.manage_sales'");
        try {
            create(SALES_ADMIN_TOKEN, "rr.sa.off", null).andExpect(status().isForbidden());
        } finally {
            jdbc.update("UPDATE role_assignment_rule SET active = true WHERE giver_permission = 'employees.manage_sales'");
        }
        create(SALES_ADMIN_TOKEN, "rr.sa.on", null).andExpect(status().isCreated());
    }
}
