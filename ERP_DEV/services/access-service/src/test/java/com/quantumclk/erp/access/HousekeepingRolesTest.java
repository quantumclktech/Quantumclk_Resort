package com.quantumclk.erp.access;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 2.3-M5 (plan §3.5, D-481; ADR-007 §2): HOUSEKEEPING_SUPERVISOR and HOUSEKEEPER, given only by an ADMIN with
 * roles.assign, main department Housekeeping, invite naming the role. A Sales Admin can't give them.
 */
class HousekeepingRolesTest extends IdentityStack {

    static final String SALES_ADMIN_TOKEN = token(List.of("SALES_ADMIN"), List.of("employees.manage_sales", "employees.read"));

    private ResultActions create(String auth, String username, String role) throws Exception {
        String body = """
                {"firstName":"Lata","lastName":"Gowda","email":"%s@example.test","username":"%s","mobile":"+9196%08d"%s,"pan":"%s"}"""
                .formatted(username, username, Math.abs(username.hashCode()) % 100000000,
                        role == null ? "" : ",\"jobRole\":\"" + role + "\"", TestSupport.pan(username));
        return mvc.perform(post("/api/v1/admin/employees").header("Authorization", auth)
                .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(body));
    }

    private String created(String username, String role) throws Exception {
        String r = create(ADMIN_TOKEN, username, role).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    @Test
    void anAdminGivesBothHousekeepingRolesInTheHousekeepingDepartment() throws Exception {
        String hk = created("hk.one", "HOUSEKEEPER");
        mvc.perform(get("/api/v1/admin/employees/" + hk).header("Authorization", ADMIN_TOKEN))
                .andExpect(jsonPath("$.jobRole").value("HOUSEKEEPER")).andExpect(jsonPath("$.departments[0]").value("HOUSEKEEPING"));
        assertThat(IDP.roles.get(idpSubject(hk))).containsExactly("HOUSEKEEPER");
        assertThat(MAIL.to("hk.one@example.test").getLast().getText()).contains("Housekeeper");

        String sup = created("hk.sup", "HOUSEKEEPING_SUPERVISOR");
        mvc.perform(get("/api/v1/admin/employees/" + sup).header("Authorization", ADMIN_TOKEN))
                .andExpect(jsonPath("$.jobRole").value("HOUSEKEEPING_SUPERVISOR")).andExpect(jsonPath("$.departments[0]").value("HOUSEKEEPING"));
        assertThat(IDP.roles.get(idpSubject(sup))).containsExactly("HOUSEKEEPING_SUPERVISOR");
        assertThat(MAIL.to("hk.sup@example.test").getLast().getText()).contains("Housekeeping Supervisor");
    }

    @Test
    void aSalesAdminOrAnAdminWithoutRolesAssignCannotGiveThem() throws Exception {
        String noAssign = token(List.of("ADMIN"), List.of("employees.read", "employees.manage"));
        for (String role : List.of("HOUSEKEEPER", "HOUSEKEEPING_SUPERVISOR")) {
            create(SALES_ADMIN_TOKEN, "hk.no.sa." + role.toLowerCase(), role).andExpect(status().isForbidden());
            create(noAssign, "hk.no.ad." + role.toLowerCase(), role).andExpect(status().isForbidden());
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employee WHERE username LIKE 'hk.no.%'", Integer.class)).isZero();
    }

    @Test
    void roleChangesStayInsideHousekeeping() throws Exception {   // mover rule D-425
        String id = created("hk.promote", "HOUSEKEEPER");
        mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"role\":\"HOUSEKEEPING_SUPERVISOR\",\"reason\":\"Promoted\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.jobRole").value("HOUSEKEEPING_SUPERVISOR"));
        assertThat(IDP.roles.get(idpSubject(id))).containsExactly("HOUSEKEEPING_SUPERVISOR");
        mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"role\":\"SALES_EXECUTIVE\",\"reason\":\"x\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROLE_NOT_ALLOWED_IN_DEPARTMENT"));
    }

    @Test
    void theRulesTableListsBothAsGivenByRolesAssignAndNotSensitive() throws Exception {
        for (String role : List.of("HOUSEKEEPER", "HOUSEKEEPING_SUPERVISOR")) {
            mvc.perform(get("/api/v1/admin/role-rules").header("Authorization", ADMIN_TOKEN)).andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.giverPermission == 'roles.assign' && @.targetRole == '" + role + "')].mode").value("GIVE"))
                    .andExpect(jsonPath("$[?(@.giverPermission == 'roles.assign' && @.targetRole == '" + role + "')].sensitive").value(false));
        }
    }
}
