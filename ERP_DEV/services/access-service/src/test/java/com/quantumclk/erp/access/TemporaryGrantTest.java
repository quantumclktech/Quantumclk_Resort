package com.quantumclk.erp.access;

import com.quantumclk.erp.security.RoleBundles;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 2.2-R6b slice 2 (plan §3.2–§3.5, §3.8, §4 items 2–6, 8, 9; D-148, D-224, D-443, D-453…D-455): temporary grants. One
 * extra permission for one person, with a reason and at most 7 days; DIRECT is active at once, a sensitive permission
 * needs a second Administrator; revoke removes it from Auth0 first; Auth0 failures leave nothing half done.
 */
class TemporaryGrantTest extends IdentityStack {

    /** What a real Administrator's token carries (role-bundles.json = tenant.yaml), grants.manage included. */
    static final List<String> ADMIN_PERMS = List.copyOf(RoleBundles.load().permissionsOf("ADMIN"));

    String admin(String name) {
        return existingEmployee(name, "ADMIN", "ADMIN");
    }

    String adminToken(String adminId) {
        return tokenFor(adminId, List.of("ADMIN"), ADMIN_PERMS, true);
    }

    ResultActions give(String token, String employeeId, String permission, int hours, String reason) throws Exception {
        return mvc.perform(post("/api/v1/admin/employees/" + employeeId + "/grants").header("Authorization", token)
                .contentType("application/json")
                .content("{\"permission\":\"" + permission + "\",\"hours\":" + hours + ",\"reason\":\"" + reason + "\"}"));
    }

    String given(String token, String employeeId, String permission) throws Exception {
        String r = give(token, employeeId, permission, 24, "Covers the membership desk, Sat to Mon").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    ResultActions act(String token, String grantId, String action, String body) throws Exception {
        return mvc.perform(post("/api/v1/admin/grants/" + grantId + "/" + action).header("Authorization", token)
                .contentType("application/json").content(body));
    }

    String grantStatus(String id) {
        return jdbc.queryForObject("SELECT status FROM temporary_grant WHERE id = ?::uuid", String.class, id);
    }

    int grantsOf(String employeeId) {
        return jdbc.queryForObject("SELECT count(*) FROM temporary_grant WHERE employee_id = ?::uuid", Integer.class, employeeId);
    }

    List<String> audit(String employeeId) {
        return jdbc.queryForList("SELECT action FROM audit_event WHERE entity_id = ?::uuid ORDER BY occurred_at", String.class, employeeId);
    }

    Set<String> direct(String employeeId) {
        return IDP.direct.getOrDefault(idpSubject(employeeId), Set.of());
    }

    // ---- giving ---------------------------------------------------------------------------------------------------

    @Test
    void aDirectGrantIsActiveAtOnceAndInAuth0() throws Exception {   // plan §3.5: add, then the change marker
        String adm = admin("tg.adm1");
        String exec = existingEmployee("tg.exec1", "SALES_EXECUTIVE", "SALES");
        String sub = idpSubject(exec);
        String body = give(adminToken(adm), exec, "memberships.read_all", 72, "Covers the membership desk, Sat to Mon")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE")).andExpect(jsonPath("$.kind").value("DIRECT"))
                .andExpect(jsonPath("$.permission").value("memberships.read_all"))
                .andExpect(jsonPath("$.durationHours").value(72))
                .andExpect(jsonPath("$.startsAt").exists()).andExpect(jsonPath("$.expiresAt").exists())
                .andReturn().getResponse().getContentAsString();
        Instant expires = Instant.parse(JSON.readTree(body).get("expiresAt").asString());
        assertThat(expires).isCloseTo(Instant.now().plus(Duration.ofHours(72)), within(Duration.ofMinutes(1)));
        assertThat(direct(exec)).containsExactly("memberships.read_all");
        verify(TestSupport.REDIS, atLeastOnce()).set(eq("erp:permchanged:" + sub), anyString(), org.mockito.ArgumentMatchers.any(Duration.class));
        assertThat(IDP.loggedOut).doesNotContain(sub);   // adding access needs no sign-out
        assertThat(audit(exec)).containsSubsequence("GRANT_CREATED", "GRANT_ACTIVATED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM identity_repair WHERE employee_id = ?::uuid", Integer.class, exec)).isZero();
    }

    @Test
    void aMenuPermissionCanBeGrantedToo() throws Exception {   // D-454: ENFORCED or MENU
        String adm = admin("tg.menu.adm");
        String mem = existingEmployee("tg.menu.mem", "MEMBERSHIP", "MEMBERSHIP");
        give(adminToken(adm), mem, "leads.read_team", 8, "Sees the team while the manager is away").andExpect(status().isCreated());
    }

    @Test
    void whatCantBeGrantedIsRefused() throws Exception {   // plan §3.2, §4 item 3
        String adm = admin("tg.ref.adm");
        String t = adminToken(adm);
        String exec = existingEmployee("tg.ref.exec", "SALES_EXECUTIVE", "SALES");
        String reason = "Covers the membership desk";
        give(t, exec, "leads.assign", 8, reason).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NOT_GRANTABLE"));     // RESERVED
        give(t, exec, "guests.provision", 8, reason).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NOT_GRANTABLE")); // machine-only
        give(t, exec, "nope.nothing", 8, reason).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NOT_GRANTABLE"));
        give(t, exec, "memberships.register", 8, reason).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_HELD"));
        give(t, adm, "leads.read_team", 8, reason).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OWN_ACCOUNT"));
        give(t, exec, "audit.read", 0, reason).andExpect(status().isBadRequest());
        give(t, exec, "audit.read", 169, reason).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TOO_LONG"));   // > 7 days
        give(t, exec, "audit.read", 8, "  ").andExpect(status().isBadRequest());
        assertThat(grantsOf(exec)).isZero();
        assertThat(direct(exec)).isEmpty();
    }

    @Test
    void theGiverMustHoldThePermission() throws Exception {   // D-148 subset rule, D-454
        String giver = existingEmployee("tg.sub.giver", "MANAGER", "ADMIN");   // a made-up holder of grants.manage without audit.read
        String exec = existingEmployee("tg.sub.exec", "SALES_EXECUTIVE", "SALES");
        String t = tokenFor(giver, List.of("MANAGER"), List.of("grants.manage", "employees.read", "memberships.read_all"), true);
        give(t, exec, "audit.read", 8, "Looks at the audit log").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_YOURS_TO_GIVE"));
        give(t, exec, "memberships.read_all", 8, "Covers the membership desk").andExpect(status().isCreated());
    }

    @Test
    void onlyActiveEmployeesAndOneOpenGrantPerPermission() throws Exception {
        String adm = admin("tg.one.adm");
        String t = adminToken(adm);
        String exec = existingEmployee("tg.one.exec", "SALES_EXECUTIVE", "SALES");
        given(t, exec, "audit.read");
        give(t, exec, "audit.read", 4, "Again for the same thing").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GRANT_OPEN"));
        String off = existingEmployee("tg.one.off", "SALES_EXECUTIVE", "SALES");
        jdbc.update("UPDATE employee SET status = 'DISABLED' WHERE id = ?::uuid", off);
        give(t, off, "audit.read", 4, "Covers the membership desk").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMPLOYEE_NOT_ACTIVE"));
    }

    @Test
    void givingNeedsGrantsManageAndAFreshOtp() throws Exception {   // D-453, D-191
        String adm = admin("tg.perm.adm");
        String exec = existingEmployee("tg.perm.exec", "SALES_EXECUTIVE", "SALES");
        List<String> noGrants = new ArrayList<>(ADMIN_PERMS);
        noGrants.remove("grants.manage");
        give(tokenFor(adm, List.of("ADMIN"), noGrants, true), exec, "audit.read", 4, "Looks at the audit log").andExpect(status().isForbidden());
        give(tokenFor(adm, List.of("ADMIN"), ADMIN_PERMS, false), exec, "audit.read", 4, "Looks at the audit log")
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        assertThat(grantsOf(exec)).isZero();
    }

    // ---- four-eyes ------------------------------------------------------------------------------------------------

    @Test
    void aSensitivePermissionWaitsForASecondAdministrator() throws Exception {   // D-224, D-416, ADR-007 §4 rule 6
        String first = admin("tg.fe.a");
        String second = admin("tg.fe.b");
        String mgr = existingEmployee("tg.fe.mgr", "MANAGER", "ADMIN");
        String id = JSON.readTree(give(adminToken(first), mgr, "employees.manage", 48, "Runs onboarding while HR is away")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.kind").value("FOUR_EYES")).andExpect(jsonPath("$.expiresAt").doesNotExist())
                .andReturn().getResponse().getContentAsString()).get("id").asString();
        assertThat(direct(mgr)).isEmpty();

        act(adminToken(first), id, "approve", "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OWN_REQUEST"));
        act(tokenFor(second, List.of("ADMIN"), ADMIN_PERMS, false), id, "approve", "{}")
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        assertThat(grantStatus(id)).isEqualTo("PENDING");

        String body = act(adminToken(second), id, "approve", "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE")).andExpect(jsonPath("$.decidedAt").exists())
                .andReturn().getResponse().getContentAsString();
        Instant expires = Instant.parse(JSON.readTree(body).get("expiresAt").asString());
        assertThat(expires).isCloseTo(Instant.now().plus(Duration.ofHours(48)), within(Duration.ofMinutes(1)));   // from approval
        assertThat(direct(mgr)).containsExactly("employees.manage");
        assertThat(audit(mgr)).containsSubsequence("GRANT_CREATED", "GRANT_APPROVED", "GRANT_ACTIVATED");
    }

    @Test
    void withNoOtherAdministratorASensitiveGrantIsRefused() throws Exception {   // D-443
        String lone = admin("tg.lone");
        String mgr = existingEmployee("tg.lone.mgr", "MANAGER", "ADMIN");
        List<String> others = new ArrayList<>(jdbc.queryForList(
                "SELECT id::text FROM employee WHERE job_role = 'ADMIN' AND id <> ?::uuid", String.class, lone));
        List<String> statuses = new ArrayList<>();
        for (String o : others) statuses.add(jdbc.queryForObject("SELECT status FROM employee WHERE id = ?::uuid", String.class, o));
        try {
            jdbc.update("UPDATE employee SET status = 'DISABLED' WHERE job_role = 'ADMIN' AND id <> ?::uuid", lone);
            give(adminToken(lone), mgr, "roles.assign", 24, "Changes roles while I am away")
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_SECOND_ADMIN"));
        } finally {
            for (int i = 0; i < others.size(); i++)
                jdbc.update("UPDATE employee SET status = ? WHERE id = ?::uuid", statuses.get(i), others.get(i));
        }
        assertThat(grantsOf(mgr)).isZero();
    }

    @Test
    void rejectNeedsAReasonAndCancelIsForTheRequester() throws Exception {
        String first = admin("tg.rc.a");
        String second = admin("tg.rc.b");
        String mgr = existingEmployee("tg.rc.mgr", "MANAGER", "ADMIN");
        String id = given(adminToken(first), mgr, "employees.manage");
        act(adminToken(second), id, "reject", "{}").andExpect(status().isBadRequest());
        act(adminToken(second), id, "reject", "{\"reason\":\"Not needed this week\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED")).andExpect(jsonPath("$.decisionReason").value("Not needed this week"));

        String id2 = given(adminToken(first), mgr, "employees.manage");
        act(adminToken(second), id2, "cancel", "{}").andExpect(status().isForbidden());
        act(adminToken(first), id2, "cancel", "{}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        act(adminToken(second), id2, "approve", "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_PENDING"));
        assertThat(direct(mgr)).isEmpty();
        assertThat(audit(mgr)).contains("GRANT_REJECTED", "GRANT_CANCELLED");
    }

    @Test
    void anUndecidedSensitiveGrantExpiresAfterSevenDays() throws Exception {   // D-444
        String first = admin("tg.exp.a");
        admin("tg.exp.b");
        String mgr = existingEmployee("tg.exp.mgr", "MANAGER", "ADMIN");
        String id = given(adminToken(first), mgr, "employees.manage");
        jdbc.update("UPDATE temporary_grant SET requested_at = now() - interval '8 days' WHERE id = ?::uuid", id);
        mvc.perform(get("/api/v1/admin/grants").header("Authorization", adminToken(first))).andExpect(status().isOk());
        assertThat(grantStatus(id)).isEqualTo("EXPIRED");
        assertThat(audit(mgr)).contains("GRANT_EXPIRED");
    }

    // ---- revoke ---------------------------------------------------------------------------------------------------

    @Test
    void revokeRemovesItFromAuth0FirstThenMarksAndSignsOut() throws Exception {   // plan §3.5, D-448
        String adm = admin("tg.rev.adm");
        String exec = existingEmployee("tg.rev.exec", "SALES_EXECUTIVE", "SALES");
        String sub = idpSubject(exec);
        String id = given(adminToken(adm), exec, "audit.read");
        act(adminToken(adm), id, "revoke", "{}").andExpect(status().isBadRequest());   // reason required
        act(tokenFor(adm, List.of("ADMIN"), ADMIN_PERMS, false), id, "revoke", "{\"reason\":\"Desk covered again\"}")
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        IDP.calls.clear();
        act(adminToken(adm), id, "revoke", "{\"reason\":\"Desk covered again\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED")).andExpect(jsonPath("$.endedAt").exists())
                .andExpect(jsonPath("$.endReason").value("Desk covered again"));
        assertThat(direct(exec)).isEmpty();
        assertThat(IDP.calls).containsSubsequence("removePermissions:" + sub, "logout:" + sub);
        assertThat(audit(exec)).contains("GRANT_REVOKED");
        act(adminToken(adm), id, "revoke", "{\"reason\":\"Again\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_ACTIVE"));
    }

    @Test
    void whenAuth0RefusesTheRemovalTheGrantStaysActive() throws Exception {   // never "ended" while Auth0 still grants
        String adm = admin("tg.revf.adm");
        String exec = existingEmployee("tg.revf.exec", "SALES_EXECUTIVE", "SALES");
        String id = given(adminToken(adm), exec, "audit.read");
        IDP.failOn.add("removePermissions");
        act(adminToken(adm), id, "revoke", "{\"reason\":\"Desk covered again\"}").andExpect(status().isBadGateway());
        assertThat(grantStatus(id)).isEqualTo("ACTIVE");
        assertThat(direct(exec)).containsExactly("audit.read");
    }

    @Test
    void revokeStillCompletesWhenOnlyTheSignOutIsRefused() throws Exception {   // logout best effort, as D-450
        String adm = admin("tg.revl.adm");
        String exec = existingEmployee("tg.revl.exec", "SALES_EXECUTIVE", "SALES");
        String id = given(adminToken(adm), exec, "audit.read");
        IDP.failOn.add("logout");
        act(adminToken(adm), id, "revoke", "{\"reason\":\"Desk covered again\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"));
        assertThat(direct(exec)).isEmpty();
        assertThat(jdbc.queryForObject("""
                SELECT after_json::text FROM audit_event WHERE entity_id = ?::uuid AND action = 'GRANT_REVOKED'""", String.class, exec))
                .contains("\"sessionsEnded\": false");
    }

    // ---- Auth0 failures and repair --------------------------------------------------------------------------------

    @Test
    void anAuth0FailureWhenGivingChangesNothing() throws Exception {   // 502, no row, no Auth0 permission
        String adm = admin("tg.f.adm");
        String exec = existingEmployee("tg.f.exec", "SALES_EXECUTIVE", "SALES");
        IDP.failOn.add("addPermissions");
        give(adminToken(adm), exec, "audit.read", 4, "Looks at the audit log").andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("The identity system is unavailable; nothing was changed. Try again."));
        assertThat(grantsOf(exec)).isZero();
        assertThat(direct(exec)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM identity_repair WHERE employee_id = ?::uuid", Integer.class, exec)).isZero();
    }

    @Test
    void aFailedApprovalIsKeptAsFailedAndCanBeApprovedAgain() throws Exception {   // as R6a role requests
        String first = admin("tg.fa.a");
        String second = admin("tg.fa.b");
        String mgr = existingEmployee("tg.fa.mgr", "MANAGER", "ADMIN");
        String id = given(adminToken(first), mgr, "employees.manage");
        IDP.failOn.add("addPermissions");
        act(adminToken(second), id, "approve", "{}").andExpect(status().isBadGateway());
        assertThat(grantStatus(id)).isEqualTo("FAILED");
        assertThat(audit(mgr)).contains("GRANT_FAILED");
        IDP.failOn.clear();
        act(adminToken(second), id, "approve", "{}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        assertThat(direct(mgr)).containsExactly("employees.manage");
    }

    @Test
    void whenTheUndoFailsTooTheRepairJobSetsAuth0ToTheActiveGrants() throws Exception {   // D-449 extended (D-455)
        String adm = admin("tg.rep.adm");
        String exec = existingEmployee("tg.rep.exec", "SALES_EXECUTIVE", "SALES");
        String sub = idpSubject(exec);
        String kept = given(adminToken(adm), exec, "memberships.read_all");        // an ACTIVE grant
        IDP.direct.get(sub).remove("memberships.read_all");                       // … missing in Auth0
        IDP.direct.get(sub).add("roles.assign");                                   // … and a stray direct permission
        IDP.failOn.add("removePermissions");                                       // the undo below fails
        IDP.failOn.add("addPermissions");
        give(adminToken(adm), exec, "audit.read", 4, "Looks at the audit log").andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("The identity system is unavailable. Nothing was changed in the ERP; the sign-in "
                        + "system is being set back automatically. Try again later."));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM identity_repair WHERE employee_id = ?::uuid", Integer.class, exec)).isOne();

        IDP.failOn.clear();
        jdbc.update("UPDATE identity_repair SET requested_at = now() - interval '2 minutes' WHERE employee_id = ?::uuid", exec);
        jobs.sync();
        assertThat(direct(exec)).containsExactly("memberships.read_all");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM identity_repair WHERE employee_id = ?::uuid", Integer.class, exec)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT after_json::text FROM audit_event WHERE entity_id = ?::uuid AND action = 'IDENTITY_REPAIRED'""", String.class, exec))
                .contains("memberships.read_all");
        assertThat(grantStatus(kept)).isEqualTo("ACTIVE");
    }

    // ---- lists ----------------------------------------------------------------------------------------------------

    @Test
    void grantsAreListedForGrantsManageAndOnTheStaffPage() throws Exception {
        String adm = admin("tg.list.adm");
        String exec = existingEmployee("tg.list.exec", "SALES_EXECUTIVE", "SALES");
        String id = given(adminToken(adm), exec, "audit.read");
        mvc.perform(get("/api/v1/admin/grants?status=ACTIVE").header("Authorization", adminToken(adm))).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(id)));
        mvc.perform(get("/api/v1/admin/employees/" + exec + "/grants").header("Authorization", token(List.of("MANAGER"), List.of("employees.read"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].requestedByName").exists()).andExpect(jsonPath("$[0].employeeName").exists());
        mvc.perform(get("/api/v1/admin/grants").header("Authorization", token(List.of("MANAGER"), List.of("employees.read"))))
                .andExpect(status().isForbidden());
    }
}
