package com.quantumclk.erp.access;

import com.quantumclk.erp.access.employee.GrantService;
import com.quantumclk.erp.security.RoleBundles;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 2.2-R6b slice 3 (plan §3.6, §3.7, §3.8, §4 items 7, 10, 11; D-455, D-456): the expiry job removes due grants from Auth0
 * and marks them EXPIRED (retrying while Auth0 refuses, skipping rows another instance holds); deactivation ends a
 * person's grants; the Permissions screen counts temporary holders.
 */
class GrantExpiryTest extends IdentityStack {

    static final List<String> ADMIN_PERMS = List.copyOf(RoleBundles.load().permissionsOf("ADMIN"));

    @Autowired GrantService grants;
    @Autowired DataSource dataSource;

    String admin(String name) {
        return existingEmployee(name, "ADMIN", "ADMIN");
    }

    String given(String adminId, String employeeId, String permission) throws Exception {
        String r = mvc.perform(post("/api/v1/admin/employees/" + employeeId + "/grants")
                        .header("Authorization", tokenFor(adminId, List.of("ADMIN"), ADMIN_PERMS, true)).contentType("application/json")
                        .content("{\"permission\":\"" + permission + "\",\"hours\":4,\"reason\":\"Covers the membership desk\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    void makeDue(String grantId) {
        jdbc.update("UPDATE temporary_grant SET starts_at = now() - interval '5 hours', expires_at = now() - interval '1 minute' WHERE id = ?::uuid", grantId);
    }

    String grantStatus(String id) {
        return jdbc.queryForObject("SELECT status FROM temporary_grant WHERE id = ?::uuid", String.class, id);
    }

    /** existingEmployee() doesn't create the fake Auth0 account; deactivating needs it (setEnabled). */
    void inAuth0(String employeeId) {
        String sub = idpSubject(employeeId);
        IDP.users.put(sub, new com.quantumclk.erp.access.identity.IdentityAdmin.UserState(sub, sub + "@example.test", true, true, 1, null));
    }

    Set<String> direct(String employeeId) {
        return IDP.direct.getOrDefault(idpSubject(employeeId), Set.of());
    }

    // ---- expiry job -----------------------------------------------------------------------------------------------

    @Test
    void theJobEndsDueGrantsOnly() throws Exception {   // plan §3.6
        String adm = admin("ge.due.adm");
        String exec = existingEmployee("ge.due.exec", "SALES_EXECUTIVE", "SALES");
        String sub = idpSubject(exec);
        String due = given(adm, exec, "audit.read");
        String later = given(adm, exec, "memberships.read_all");
        makeDue(due);
        IDP.calls.clear();

        grants.expireDue();

        assertThat(grantStatus(due)).isEqualTo("EXPIRED");
        assertThat(grantStatus(later)).isEqualTo("ACTIVE");
        assertThat(direct(exec)).containsExactly("memberships.read_all");
        assertThat(IDP.calls).containsSubsequence("removePermissions:" + sub, "logout:" + sub);
        assertThat(jdbc.queryForObject("""
                SELECT actor_label FROM audit_event WHERE entity_id = ?::uuid AND action = 'GRANT_EXPIRED'""", String.class, exec))
                .isEqualTo("SYSTEM_SYNC");
        assertThat(jdbc.queryForObject("SELECT ended_at IS NOT NULL FROM temporary_grant WHERE id = ?::uuid", Boolean.class, due)).isTrue();
    }

    @Test
    void whileAuth0RefusesTheRemovalTheGrantStaysActiveAndIsRetried() throws Exception {
        String adm = admin("ge.retry.adm");
        String exec = existingEmployee("ge.retry.exec", "SALES_EXECUTIVE", "SALES");
        String due = given(adm, exec, "audit.read");
        makeDue(due);
        IDP.failOn.add("removePermissions");
        grants.expireDue();
        assertThat(grantStatus(due)).isEqualTo("ACTIVE");
        assertThat(direct(exec)).containsExactly("audit.read");

        IDP.failOn.clear();
        grants.expireDue();
        assertThat(grantStatus(due)).isEqualTo("EXPIRED");
        assertThat(direct(exec)).isEmpty();
    }

    @Test
    void aGrantHeldByAnotherInstanceIsSkipped() throws Exception {   // SKIP LOCKED: several instances are safe (D-456)
        String adm = admin("ge.lock.adm");
        String exec = existingEmployee("ge.lock.exec", "SALES_EXECUTIVE", "SALES");
        String due = given(adm, exec, "audit.read");
        makeDue(due);
        try (Connection other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            try (PreparedStatement s = other.prepareStatement("SELECT id FROM temporary_grant WHERE id = ?::uuid FOR UPDATE")) {
                s.setString(1, due);
                s.executeQuery();
            }
            grants.expireDue();   // must not wait for the other instance
            assertThat(grantStatus(due)).isEqualTo("ACTIVE");
            other.rollback();
        }
        grants.expireDue();
        assertThat(grantStatus(due)).isEqualTo("EXPIRED");
    }

    // ---- deactivation ---------------------------------------------------------------------------------------------

    @Test
    void deactivationEndsActiveGrantsAndCancelsWaitingOnes() throws Exception {   // plan §3.7, D-456
        String first = admin("ge.off.a");
        admin("ge.off.b");
        String mgr = existingEmployee("ge.off.mgr", "MANAGER", "ADMIN");
        String active = given(first, mgr, "audit.read");
        String waiting = given(first, mgr, "employees.manage");   // sensitive: PENDING
        inAuth0(mgr);
        assertThat(grantStatus(waiting)).isEqualTo("PENDING");

        mvc.perform(patch("/api/v1/admin/employees/" + mgr + "/status").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"active\":false,\"reason\":\"Left the company\"}")).andExpect(status().isOk());

        assertThat(grantStatus(active)).isEqualTo("REVOKED");
        assertThat(grantStatus(waiting)).isEqualTo("CANCELLED");
        assertThat(direct(mgr)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT end_reason FROM temporary_grant WHERE id = ?::uuid", String.class, active))
                .isEqualTo("Employee deactivated");
    }

    @Test
    void deactivationCompletesWhenAuth0RefusesTheRemovalAndTheRepairJobFinishesIt() throws Exception {   // as D-450
        String adm = admin("ge.offf.adm");
        String exec = existingEmployee("ge.offf.exec", "SALES_EXECUTIVE", "SALES");
        String active = given(adm, exec, "audit.read");
        inAuth0(exec);
        IDP.failOn.add("removePermissions");

        mvc.perform(patch("/api/v1/admin/employees/" + exec + "/status").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"active\":false,\"reason\":\"Left the company\"}")).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT status FROM employee WHERE id = ?::uuid", String.class, exec)).isEqualTo("DISABLED");
        assertThat(grantStatus(active)).isEqualTo("REVOKED");   // the account is blocked: nothing can use the permission
        assertThat(direct(exec)).containsExactly("audit.read");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM identity_repair WHERE employee_id = ?::uuid", Integer.class, exec)).isOne();

        IDP.failOn.clear();
        jdbc.update("UPDATE identity_repair SET requested_at = now() - interval '2 minutes' WHERE employee_id = ?::uuid", exec);
        jobs.sync();
        assertThat(direct(exec)).isEmpty();   // removed before a reactivation could bring it back
    }

    // ---- Permissions screen ---------------------------------------------------------------------------------------

    int temporaryHolders(String code) throws Exception {
        String r = mvc.perform(get("/api/v1/admin/permissions").header("Authorization", ADMIN_TOKEN)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        for (var p : JSON.readTree(r)) if (code.equals(p.get("code").asString())) return p.get("temporaryHolders").asInt();
        throw new AssertionError(code + " not listed");
    }

    @Test
    void thePermissionsScreenCountsActiveTemporaryHolders() throws Exception {   // plan §3.8
        String adm = admin("ge.ph.adm");
        String exec = existingEmployee("ge.ph.exec", "SALES_EXECUTIVE", "SALES");
        int before = temporaryHolders("leads.read_team");
        String g = given(adm, exec, "leads.read_team");
        assertThat(temporaryHolders("leads.read_team")).isEqualTo(before + 1);
        makeDue(g);
        grants.expireDue();
        assertThat(temporaryHolders("leads.read_team")).isEqualTo(before);
    }
}
