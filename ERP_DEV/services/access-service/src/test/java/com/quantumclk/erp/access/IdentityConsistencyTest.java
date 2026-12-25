package com.quantumclk.erp.access;

import com.quantumclk.erp.access.identity.IdentityAdmin;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 2.2-R6a-F1 (Q-219; D-448, D-449, D-450): an admin action that makes several Auth0 calls never leaves Auth0 half
 * changed. The protective call runs first (sessions end before a role, scope or OTP change; Deactivate blocks first),
 * and a later failure puts the earlier changes back, so "nothing was changed" is true. Found live on 2026-12-25: an
 * approval whose logout Auth0 refused left the ADMIN role in Auth0 while the ERP said MANAGER.
 */
class IdentityConsistencyTest extends IdentityStack {

    static final String ADMIN_TOKEN_FRESH = tokenWithOtp();

    private static String tokenWithOtp() {
        return "Bearer " + TestSupport.sign(TestSupport.claims(ADMIN, List.of("ADMIN"),
                List.of("employees.read", "employees.manage", "roles.assign", "audit.read")).build());
    }

    /** An employee already set up in the fake Auth0: job role, primary department, enabled account. */
    private String employee(String username, String role, String department) {
        String id = existingEmployee(username, role, department);
        String sub = idpSubject(id);
        IDP.users.put(sub, new IdentityAdmin.UserState(sub, username + "@example.test", true, true, 1, null));
        return id;
    }

    private ResultActions changeRole(String id, String role) throws Exception {
        return mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", ADMIN_TOKEN_FRESH)
                .contentType("application/json").content("{\"role\":\"" + role + "\",\"reason\":\"Leads the desk\"}"));
    }

    private ResultActions move(String id, String json) throws Exception {
        return mvc.perform(put("/api/v1/admin/employees/" + id + "/assignment").header("Authorization", ADMIN_TOKEN_FRESH)
                .contentType("application/json").content(json));
    }

    private String jobRole(String id) {
        return jdbc.queryForObject("SELECT job_role FROM employee WHERE id = ?::uuid", String.class, id);
    }

    private int audits(String id, String action) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM audit_event WHERE entity_id = ?::uuid AND action = ?", Integer.class, id, action);
        return n == null ? 0 : n;
    }

    private int repairRows(String id) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM identity_repair WHERE employee_id = ?::uuid", Integer.class, id);
        return n == null ? 0 : n;
    }

    static final String SET_BACK = "The identity system is unavailable. Nothing was changed in the ERP; the sign-in system "
            + "is being set back automatically. Try again later.";

    private List<String> callsFor(String sub) {
        return IDP.calls.stream().filter(c -> c.endsWith(sub)).map(c -> c.substring(0, c.indexOf(':'))).toList();
    }

    @Test
    void aRoleChangeWhoseSignOutIsRefusedChangesNothingInAuth0() throws Exception {   // test 1: the live bug of 2026-12-25
        String id = employee("f1.role", "SALES_EXECUTIVE", "SALES");
        String sub = idpSubject(id);
        IDP.failOn.add("logout");
        changeRole(id, "SALES_ADMIN").andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("UPSTREAM_FAILED"))
                .andExpect(jsonPath("$.message").value("The identity system is unavailable; nothing was changed. Try again."));
        assertThat(IDP.roles.get(sub)).containsExactly("SALES_EXECUTIVE");
        assertThat(jobRole(id)).isEqualTo("SALES_EXECUTIVE");
        assertThat(audits(id, "EMPLOYEE_ROLE_CHANGED")).isZero();
        assertThat(repairRows(id)).isZero();   // nothing changed in Auth0, so nothing to repair (step 2)
    }

    @Test
    void anApprovalWhoseSignOutIsRefusedFailsWithTheRoleUnchangedInAuth0() throws Exception {   // test 2
        String manager = existingEmployee("f1.rq.mgr", "MANAGER", "ADMIN");
        String exec = employee("f1.rq.exec", "SALES_EXECUTIVE", "SALES");
        String sub = idpSubject(exec);
        String admin = existingEmployee("f1.rq.adm", "ADMIN", "ADMIN");
        String r = mvc.perform(post("/api/v1/admin/employees/" + exec + "/role-requests")
                        .header("Authorization", tokenFor(manager, List.of("MANAGER"), List.of("employees.read", "roles.request"), true))
                        .contentType("application/json").content("{\"toRole\":\"SALES_ADMIN\",\"reason\":\"Leads the desk\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String requestId = JSON.readTree(r).get("id").asString();

        IDP.failOn.add("logout");
        mvc.perform(post("/api/v1/admin/role-requests/" + requestId + "/approve")
                        .header("Authorization", tokenFor(admin, List.of("ADMIN"), List.of("employees.read", "employees.manage", "roles.assign"), true))
                        .contentType("application/json").content("{}"))
                .andExpect(status().isBadGateway());
        assertThat(jdbc.queryForObject("SELECT status FROM role_request WHERE id = ?::uuid", String.class, requestId)).isEqualTo("FAILED");
        assertThat(IDP.roles.get(sub)).containsExactly("SALES_EXECUTIVE");
        assertThat(jobRole(exec)).isEqualTo("SALES_EXECUTIVE");
    }

    @Test
    void aRoleChangeThatStopsHalfwayInAuth0PutsTheOldRoleBack() throws Exception {   // test 3
        String id = employee("f1.half", "SALES_EXECUTIVE", "SALES");
        String sub = idpSubject(id);
        IDP.replaceStopsHalfway = true;
        changeRole(id, "SALES_ADMIN").andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("The identity system is unavailable; nothing was changed. Try again."));
        assertThat(IDP.roles.get(sub)).containsExactly("SALES_EXECUTIVE");   // not left without any job role
        assertThat(jobRole(id)).isEqualTo("SALES_EXECUTIVE");
        assertThat(repairRows(id)).isZero();   // the undo worked: nothing left to repair
    }

    @Test
    void aDepartmentMoveWhoseScopeCopyFailsPutsTheOldRoleBack() throws Exception {   // test 4
        String id = employee("f1.move", "SALES_EXECUTIVE", "SALES");
        String sub = idpSubject(id);
        IDP.failOn.add("setScope");
        // The scope can't be put back either (Auth0 keeps refusing it), so the result isn't certain: a repair row stays
        // and the message says the sign-in system is being set back (step 2, D-449).
        move(id, "{\"primaryDepartment\":\"MEMBERSHIP\",\"role\":\"MEMBERSHIP\",\"reason\":\"Moves to the membership desk\"}")
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.message").value(SET_BACK));
        assertThat(repairRows(id)).isEqualTo(1);
        assertThat(IDP.roles.get(sub)).containsExactly("SALES_EXECUTIVE");
        assertThat(IDP.scopes.get(sub)).isNull();   // never copied: the scope push failed
        assertThat(jobRole(id)).isEqualTo("SALES_EXECUTIVE");
        assertThat(audits(id, "EMPLOYEE_ASSIGNMENT_CHANGED")).isZero();
    }

    @Test
    void theProtectiveCallRunsFirst() throws Exception {   // test 7, D-448
        String a = employee("f1.order.role", "SALES_EXECUTIVE", "SALES");
        changeRole(a, "SALES_ADMIN").andExpect(status().isOk());
        assertThat(callsFor(idpSubject(a))).containsExactly("logout", "replaceJobRole");

        String b = employee("f1.order.move", "SALES_EXECUTIVE", "SALES");
        move(b, "{\"primaryDepartment\":\"MEMBERSHIP\",\"role\":\"MEMBERSHIP\",\"reason\":\"Moves\"}").andExpect(status().isOk());
        assertThat(callsFor(idpSubject(b))).containsExactly("logout", "replaceJobRole", "setScope");

        String c = employee("f1.order.otp", "SALES_EXECUTIVE", "SALES");
        mvc.perform(post("/api/v1/admin/employees/" + c + "/reset-otp").header("Authorization", ADMIN_TOKEN_FRESH)
                .contentType("application/json").content("{\"reason\":\"Lost phone\"}")).andExpect(status().isOk());
        assertThat(callsFor(idpSubject(c))).containsExactly("logout", "resetMfa");

        String d = employee("f1.order.off", "SALES_EXECUTIVE", "SALES");
        mvc.perform(patch("/api/v1/admin/employees/" + d + "/status").header("Authorization", ADMIN_TOKEN_FRESH)
                .contentType("application/json").content("{\"active\":false,\"reason\":\"Left\"}")).andExpect(status().isOk());
        assertThat(callsFor(idpSubject(d))).containsExactly("setEnabled", "logout");
    }

    @Test
    void aResetOtpWhoseFactorRemovalFailsChangesNothingButTheSignOut() throws Exception {   // test 8
        String id = employee("f1.otp", "SALES_EXECUTIVE", "SALES");
        IDP.failOn.add("resetMfa");
        mvc.perform(post("/api/v1/admin/employees/" + id + "/reset-otp").header("Authorization", ADMIN_TOKEN_FRESH)
                        .contentType("application/json").content("{\"reason\":\"Lost phone\"}"))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("UPSTREAM_FAILED"));
        assertThat(callsFor(idpSubject(id))).containsExactly("logout");
        assertThat(audits(id, "EMPLOYEE_OTP_RESET")).isZero();
    }

    @Test
    void aDeactivationWhoseSignOutIsRefusedStillCutsThePersonOff() throws Exception {   // test 9, D-450 option (a)
        String id = employee("f1.off", "SALES_EXECUTIVE", "SALES");
        String sub = idpSubject(id);
        IDP.failOn.add("logout");
        mvc.perform(patch("/api/v1/admin/employees/" + id + "/status").header("Authorization", ADMIN_TOKEN_FRESH)
                        .contentType("application/json").content("{\"active\":false,\"reason\":\"Left the company\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISABLED"));
        assertThat(IDP.users.get(sub).enabled()).isFalse();
        verify(TestSupport.REDIS).set(eq("erp:blocklist:" + sub), anyString(), eq(java.time.Duration.ofMinutes(6)));
        Map<String, Object> audit = jdbc.queryForMap("""
                SELECT reason, outcome, after_json->>'sessionsEnded' AS ended, after_json->>'note' AS note
                FROM audit_event WHERE entity_id = ?::uuid AND action = 'EMPLOYEE_DEACTIVATED'""", id);
        assertThat(audit).containsEntry("reason", "Left the company").containsEntry("outcome", "SUCCESS").containsEntry("ended", "false");
        assertThat((String) audit.get("note")).startsWith("sessions not ended: ");
    }
}
