package com.quantumclk.erp.access;

import com.quantumclk.erp.access.employee.RoleRequestService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 2.2-R6a slice 3 (plan §3.3, §3.4; D-222, D-224, D-441, D-443, D-444): role requests from a Manager, four-eyes for the
 * sensitive Administrator role, approve / reject / cancel, expiry, and an Auth0 failure that leaves nothing changed.
 */
class RoleRequestTest extends IdentityStack {

    static final List<String> ADMIN_PERMS = List.of("employees.read", "employees.manage", "roles.assign", "audit.read");
    static final List<String> MANAGER_PERMS = List.of("employees.read", "roles.request");

    @Autowired RoleRequestService requests;

    String admin(String name) {
        return existingEmployee(name, "ADMIN", "ADMIN");
    }

    String adminToken(String adminId) {
        return tokenFor(adminId, List.of("ADMIN"), ADMIN_PERMS, true);
    }

    String managerToken(String managerId) {
        return tokenFor(managerId, List.of("MANAGER"), MANAGER_PERMS, true);
    }

    ResultActions ask(String token, String employeeId, String role, String reason) throws Exception {
        return mvc.perform(post("/api/v1/admin/employees/" + employeeId + "/role-requests").header("Authorization", token)
                .contentType("application/json").content("{\"toRole\":\"" + role + "\",\"reason\":\"" + reason + "\"}"));
    }

    String asked(String token, String employeeId, String role) throws Exception {
        String r = ask(token, employeeId, role, "Covers the desk on weekends").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    ResultActions decide(String token, String requestId, String action, String body) throws Exception {
        return mvc.perform(post("/api/v1/admin/role-requests/" + requestId + "/" + action).header("Authorization", token)
                .contentType("application/json").content(body));
    }

    String jobRole(String id) {
        return jdbc.queryForObject("SELECT job_role FROM employee WHERE id = ?::uuid", String.class, id);
    }

    String requestStatus(String requestId) {
        return jdbc.queryForObject("SELECT status FROM role_request WHERE id = ?::uuid", String.class, requestId);
    }

    List<String> audit(String employeeId) {
        return jdbc.queryForList("SELECT action FROM audit_event WHERE entity_id = ?::uuid ORDER BY occurred_at", String.class, employeeId);
    }

    @Test
    void aManagerAsksAndAnAdminApproves() throws Exception {   // D-222, D-441
        String manager = existingEmployee("rq.mgr1", "MANAGER", "ADMIN");
        String exec = existingEmployee("rq.exec1", "SALES_EXECUTIVE", "SALES");
        String sub = idpSubject(exec);
        ask(managerToken(manager), exec, "SALES_ADMIN", "Leads the sales desk").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.kind").value("REQUEST"))
                .andExpect(jsonPath("$.fromRole").value("SALES_EXECUTIVE")).andExpect(jsonPath("$.toRole").value("SALES_ADMIN"))
                .andExpect(jsonPath("$.expiresAt").exists());
        assertThat(jobRole(exec)).isEqualTo("SALES_EXECUTIVE");   // nothing changes until an Admin decides

        String id = jdbc.queryForObject("SELECT id::text FROM role_request WHERE employee_id = ?::uuid", String.class, exec);
        decide(adminToken(admin("rq.adm1")), id, "approve", "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.decidedAt").exists());
        assertThat(jobRole(exec)).isEqualTo("SALES_ADMIN");
        assertThat(IDP.roles.get(sub)).containsExactly("SALES_ADMIN");
        assertThat(IDP.loggedOut).contains(sub);
        verify(TestSupport.REDIS, atLeastOnce()).set(eq("erp:permchanged:" + sub), anyString(), org.mockito.ArgumentMatchers.any(java.time.Duration.class));
        assertThat(audit(exec)).containsSubsequence("ROLE_REQUEST_CREATED", "EMPLOYEE_ROLE_CHANGED", "ROLE_REQUEST_APPROVED");
    }

    @Test
    void theAdminRoleNeedsASecondAdmin() throws Exception {   // D-224 four-eyes, D-444 requester ≠ approver
        String first = admin("rq.fe.a");
        String second = admin("rq.fe.b");
        String manager = existingEmployee("rq.fe.mgr", "MANAGER", "ADMIN");
        String id = JSON.readTree(ask(adminToken(first), manager, "ADMIN", "Second administrator for the resort")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.kind").value("FOUR_EYES"))
                .andReturn().getResponse().getContentAsString()).get("id").asString();

        decide(adminToken(first), id, "approve", "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OWN_REQUEST"));
        assertThat(jobRole(manager)).isEqualTo("MANAGER");
        decide(adminToken(second), id, "approve", "{}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        assertThat(jobRole(manager)).isEqualTo("ADMIN");
        assertThat(IDP.roles.get(idpSubject(manager))).containsExactly("ADMIN");
    }

    @Test
    void fourEyesAskingAndApprovingNeedAFreshOtp() throws Exception {   // D-191
        String first = admin("rq.otp.a");
        String second = admin("rq.otp.b");
        String manager = existingEmployee("rq.otp.mgr", "MANAGER", "ADMIN");
        String stale = tokenFor(first, List.of("ADMIN"), ADMIN_PERMS, false);
        ask(stale, manager, "ADMIN", "Second administrator for the resort")
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        String id = asked(adminToken(first), manager, "ADMIN");
        decide(tokenFor(second, List.of("ADMIN"), ADMIN_PERMS, false), id, "approve", "{}")
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        assertThat(requestStatus(id)).isEqualTo("PENDING");
    }

    @Test
    void withOnlyOneUsableAdminFourEyesIsRefused() throws Exception {   // D-443
        String lone = admin("rq.lone");
        String manager = existingEmployee("rq.lone.mgr", "MANAGER", "ADMIN");
        List<String> others = new ArrayList<>(jdbc.queryForList(
                "SELECT id::text FROM employee WHERE job_role = 'ADMIN' AND status <> 'DISABLED' AND id <> ?::uuid", String.class, lone));
        List<String> statuses = new ArrayList<>();
        for (String o : others) statuses.add(jdbc.queryForObject("SELECT status FROM employee WHERE id = ?::uuid", String.class, o));
        try {
            jdbc.update("UPDATE employee SET status = 'DISABLED' WHERE job_role = 'ADMIN' AND id <> ?::uuid", lone);
            ask(adminToken(lone), manager, "ADMIN", "Second administrator for the resort")
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_SECOND_ADMIN"));
        } finally {
            for (int i = 0; i < others.size(); i++)
                jdbc.update("UPDATE employee SET status = ? WHERE id = ?::uuid", statuses.get(i), others.get(i));
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM role_request WHERE employee_id = ?::uuid", Integer.class, manager)).isZero();
    }

    @Test
    void whatCanBeAskedFor() throws Exception {
        String manager = existingEmployee("rq.what.mgr", "MANAGER", "ADMIN");
        String exec = existingEmployee("rq.what.exec", "SALES_EXECUTIVE", "SALES");
        String mt = managerToken(manager);
        ask(mt, exec, "MANAGER", "Runs the resort now").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ROLE_NOT_ALLOWED"));
        ask(mt, exec, "ADMIN", "Runs the resort now").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ROLE_NOT_ALLOWED"));
        ask(mt, exec, "MEMBERSHIP", "Moves to the desk").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROLE_NOT_ALLOWED_IN_DEPARTMENT"));   // department moves stay with an Admin
        ask(mt, exec, "SALES_EXECUTIVE", "Nothing changes").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_CHANGE"));
        ask(mt, exec, "SALES_ADMIN", "short").andExpect(status().isBadRequest());
        ask(mt, manager, "SALES_ADMIN", "Asking for myself").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OWN_ACCOUNT"));
        ask(adminToken(admin("rq.what.adm")), exec, "SALES_ADMIN", "Admins give it directly")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_APPROVAL_NEEDED"));
        ask(token(List.of("SALES_EXECUTIVE"), List.of("leads.claim")), exec, "SALES_ADMIN", "Not allowed at all")
                .andExpect(status().isForbidden());
        ask(mt, UUID.randomUUID().toString(), "SALES_ADMIN", "Nobody by that id").andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM role_request WHERE employee_id = ?::uuid", Integer.class, exec)).isZero();
    }

    @Test
    void oneOpenRequestPerEmployee() throws Exception {   // D-444
        String manager = existingEmployee("rq.one.mgr", "MANAGER", "ADMIN");
        String exec = existingEmployee("rq.one.exec", "SALES_EXECUTIVE", "SALES");
        asked(managerToken(manager), exec, "SALES_ADMIN");
        ask(managerToken(manager), exec, "SALES_ADMIN", "Asking a second time").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REQUEST_PENDING"));
    }

    @Test
    void aManagerCannotDecide() throws Exception {
        String manager = existingEmployee("rq.mdec.mgr", "MANAGER", "ADMIN");
        String other = existingEmployee("rq.mdec.mgr2", "MANAGER", "ADMIN");
        String exec = existingEmployee("rq.mdec.exec", "SALES_EXECUTIVE", "SALES");
        String id = asked(managerToken(manager), exec, "SALES_ADMIN");
        decide(managerToken(other), id, "approve", "{}").andExpect(status().isForbidden());
        decide(managerToken(other), id, "reject", "{\"reason\":\"Not needed now\"}").andExpect(status().isForbidden());
        assertThat(requestStatus(id)).isEqualTo("PENDING");
    }

    @Test
    void approvingAStaleRequestIsRefused() throws Exception {   // plan §3.3: the employee changed since the request
        String manager = existingEmployee("rq.stale.mgr", "MANAGER", "ADMIN");
        String exec = existingEmployee("rq.stale.exec", "SALES_EXECUTIVE", "SALES");
        String id = asked(managerToken(manager), exec, "SALES_ADMIN");
        jdbc.update("UPDATE employee SET status = 'DISABLED' WHERE id = ?::uuid", exec);
        decide(adminToken(admin("rq.stale.adm")), id, "approve", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMPLOYEE_CHANGED"));
        assertThat(requestStatus(id)).isEqualTo("PENDING");
    }

    @Test
    void rejectNeedsAReason() throws Exception {
        String manager = existingEmployee("rq.rej.mgr", "MANAGER", "ADMIN");
        String exec = existingEmployee("rq.rej.exec", "SALES_EXECUTIVE", "SALES");
        String id = asked(managerToken(manager), exec, "SALES_ADMIN");
        String at = adminToken(admin("rq.rej.adm"));
        decide(at, id, "reject", "{}").andExpect(status().isBadRequest());
        decide(at, id, "reject", "{\"reason\":\"Two Sales Admins are enough\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED")).andExpect(jsonPath("$.decisionReason").value("Two Sales Admins are enough"));
        assertThat(jobRole(exec)).isEqualTo("SALES_EXECUTIVE");
        decide(at, id, "approve", "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_PENDING"));
        assertThat(audit(exec)).contains("ROLE_REQUEST_REJECTED").doesNotContain("EMPLOYEE_ROLE_CHANGED");
    }

    @Test
    void onlyTheRequesterCancels() throws Exception {
        String manager = existingEmployee("rq.can.mgr", "MANAGER", "ADMIN");
        String exec = existingEmployee("rq.can.exec", "SALES_EXECUTIVE", "SALES");
        String id = asked(managerToken(manager), exec, "SALES_ADMIN");
        decide(adminToken(admin("rq.can.adm")), id, "cancel", "{}").andExpect(status().isForbidden());
        decide(managerToken(manager), id, "cancel", "{}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        asked(managerToken(manager), exec, "SALES_ADMIN");   // a finished request no longer blocks a new one
    }

    @Test
    void oldRequestsExpire() throws Exception {   // D-444: 7 days
        String manager = existingEmployee("rq.exp.mgr", "MANAGER", "ADMIN");
        String exec = existingEmployee("rq.exp.exec", "SALES_EXECUTIVE", "SALES");
        String id = asked(managerToken(manager), exec, "SALES_ADMIN");
        assertThat(jdbc.queryForObject("SELECT expires_at - requested_at = interval '7 days' FROM role_request WHERE id = ?::uuid",
                Boolean.class, id)).isTrue();
        jdbc.update("UPDATE role_request SET expires_at = now() - interval '1 minute' WHERE id = ?::uuid", id);
        requests.expireOld();
        assertThat(requestStatus(id)).isEqualTo("EXPIRED");
        decide(adminToken(admin("rq.exp.adm")), id, "approve", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_PENDING"));
        assertThat(audit(exec)).contains("ROLE_REQUEST_EXPIRED");
    }

    @Test
    void anAuth0FailureLeavesTheRoleAndCanBeRetried() throws Exception {
        String manager = existingEmployee("rq.fail.mgr", "MANAGER", "ADMIN");
        String exec = existingEmployee("rq.fail.exec", "SALES_EXECUTIVE", "SALES");
        String id = asked(managerToken(manager), exec, "SALES_ADMIN");
        String at = adminToken(admin("rq.fail.adm"));
        IDP.down = true;
        decide(at, id, "approve", "{}").andExpect(status().isBadGateway());
        IDP.down = false;
        assertThat(requestStatus(id)).isEqualTo("FAILED");
        assertThat(jobRole(exec)).isEqualTo("SALES_EXECUTIVE");
        decide(at, id, "approve", "{}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        assertThat(jobRole(exec)).isEqualTo("SALES_ADMIN");
    }

    @Test
    void aManagerSeesOwnRequestsAndAnAdminSeesAll() throws Exception {
        String manager = existingEmployee("rq.list.mgr", "MANAGER", "ADMIN");
        String other = existingEmployee("rq.list.mgr2", "MANAGER", "ADMIN");
        String mine = asked(managerToken(manager), existingEmployee("rq.list.e1", "SALES_EXECUTIVE", "SALES"), "SALES_ADMIN");
        String theirs = asked(managerToken(other), existingEmployee("rq.list.e2", "SALES_EXECUTIVE", "SALES"), "SALES_ADMIN");
        mvc.perform(get("/api/v1/admin/role-requests").header("Authorization", managerToken(manager))).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(mine))).andExpect(jsonPath("$[*].id", not(hasItem(theirs))));
        mvc.perform(get("/api/v1/admin/role-requests?status=PENDING").header("Authorization", adminToken(admin("rq.list.adm"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$[*].id", hasItem(theirs)))
                .andExpect(jsonPath("$[*].status", everyItem(is("PENDING"))))
                .andExpect(jsonPath("$[?(@.id == '" + mine + "')].employeeName").value("Test Person"));
    }
}
