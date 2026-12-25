package com.quantumclk.erp.access;

import com.quantumclk.erp.access.identity.IdentityAdmin;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 2.2-R6a-F1 step 2 (plan §3.3; D-449): when an Auth0 change can't be put back, or access-service stops halfway, an
 * {@code identity_repair} row is left, and the sync job pushes access_db's job role and scope to Auth0 (never the
 * blocked flag, which Auth0 owns), then deletes the row and audits IDENTITY_REPAIRED.
 */
class IdentityRepairTest extends IdentityStack {

    @Autowired TransactionTemplate tx;

    private String employee(String username, String role, String department) {
        String id = existingEmployee(username, role, department);
        String sub = idpSubject(id);
        IDP.users.put(sub, new IdentityAdmin.UserState(sub, username + "@example.test", true, true, 1, null));
        return id;
    }

    /** A repair row as a crash would leave it, old enough for the job (rows under 1 minute are an action still running). */
    private void leftBehind(String id, String reason, int minutesAgo) {
        jdbc.update("INSERT INTO identity_repair (employee_id, requested_at, reason) VALUES (?::uuid, now() - make_interval(mins => ?), ?)",
                id, minutesAgo, reason);
    }

    private int repairRows(String id) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM identity_repair WHERE employee_id = ?::uuid", Integer.class, id);
        return n == null ? 0 : n;
    }

    private List<Map<String, Object>> repaired(String id) {
        return jdbc.queryForList("""
                SELECT actor_label, reason, outcome, after_json->>'jobRole' AS role, after_json->>'sessionsEnded' AS ended
                FROM audit_event WHERE entity_id = ?::uuid AND action = 'IDENTITY_REPAIRED'""", id);
    }

    @Test
    void whenTheUndoFailsTooTheJobPushesTheErpRoleAndScope() throws Exception {   // test 5
        String id = employee("rp.undo", "SALES_EXECUTIVE", "SALES");
        String sub = idpSubject(id);
        IDP.failOn.add("setScope");
        mvc.perform(put("/api/v1/admin/employees/" + id + "/assignment").header("Authorization", ADMIN_TOKEN)
                        .contentType("application/json").content("{\"primaryDepartment\":\"MEMBERSHIP\",\"role\":\"MEMBERSHIP\",\"reason\":\"Moves\"}"))
                .andExpect(status().isBadGateway());
        assertThat(repairRows(id)).isEqualTo(1);

        IDP.failOn.clear();
        jobs.sync();
        assertThat(repairRows(id)).as("a row under 1 minute old belongs to an action that may still be running").isEqualTo(1);

        jdbc.update("UPDATE identity_repair SET requested_at = now() - interval '2 minutes' WHERE employee_id = ?::uuid", id);
        jobs.sync();
        assertThat(IDP.roles.get(sub)).containsExactly("SALES_EXECUTIVE");
        assertThat(IDP.scopes.get(sub)).containsExactly("GHR", "SALES");
        assertThat(repairRows(id)).isZero();
        assertThat(repaired(id)).singleElement().satisfies(a -> {
            assertThat(a).containsEntry("actor_label", "SYSTEM_SYNC").containsEntry("outcome", "SUCCESS").containsEntry("role", "SALES_EXECUTIVE");
            assertThat((String) a.get("reason")).isNotBlank();
        });
        verify(TestSupport.REDIS, atLeastOnce()).set(eq("erp:permchanged:" + sub), anyString(), org.mockito.ArgumentMatchers.any(java.time.Duration.class));
    }

    @Test
    void aRowLeftByACrashIsRepairedFromTheErpOnceAndTheBlockedFlagIsLeftAlone() {   // test 6
        String id = employee("rp.crash", "MANAGER", "ADMIN");
        String sub = idpSubject(id);
        IDP.roles.put(sub, new java.util.ArrayList<>(List.of("ADMIN")));   // as e2e.mgr.5679761 was left on 2026-12-25
        IDP.setEnabled(sub, false);                                         // Auth0 owns the blocked flag
        IDP.calls.clear();
        leftBehind(id, "role change to ADMIN stopped halfway", 5);

        jobs.sync();
        assertThat(IDP.roles.get(sub)).containsExactly("MANAGER");
        assertThat(IDP.users.get(sub).enabled()).isFalse();
        assertThat(IDP.calls).doesNotContain("setEnabled:" + sub);
        assertThat(repairRows(id)).isZero();
        assertThat(repaired(id)).singleElement().satisfies(a -> assertThat(a).containsEntry("reason", "role change to ADMIN stopped halfway"));

        jobs.sync();   // nothing left to do: no second repair
        assertThat(repaired(id)).hasSize(1);
    }

    @Test
    void theRepairFinishesWhenEndingTheSessionsIsRefused() {   // Q-218: the dev tenant refuses session revocation
        String id = employee("rp.nologout", "MANAGER", "ADMIN");
        String sub = idpSubject(id);
        IDP.roles.put(sub, new java.util.ArrayList<>(List.of("ADMIN")));
        leftBehind(id, "left behind", 5);
        IDP.failOn.add("logout");

        jobs.sync();
        assertThat(IDP.roles.get(sub)).containsExactly("MANAGER");
        assertThat(repairRows(id)).isZero();
        assertThat(repaired(id)).singleElement().satisfies(a -> assertThat(a).containsEntry("ended", "false"));
        // The permission-change marker stops the person's older tokens at the gateway (D-434).
        verify(TestSupport.REDIS, atLeastOnce()).set(eq("erp:permchanged:" + sub), anyString(), org.mockito.ArgumentMatchers.any(java.time.Duration.class));
    }

    @Test
    void anAuth0RefusalKeepsTheRowForTheNextRun() {
        String id = employee("rp.refused", "MANAGER", "ADMIN");
        String sub = idpSubject(id);
        IDP.roles.put(sub, new java.util.ArrayList<>(List.of("ADMIN")));
        leftBehind(id, "left behind", 5);
        IDP.failOn.add("replaceJobRole");

        jobs.sync();
        assertThat(repairRows(id)).isEqualTo(1);
        assertThat(repaired(id)).isEmpty();

        IDP.failOn.clear();
        jobs.sync();
        assertThat(IDP.roles.get(sub)).containsExactly("MANAGER");
        assertThat(repairRows(id)).isZero();
    }

    @Test
    void anEmployeeLockedByARunningActionIsSkipped() throws Exception {
        String id = employee("rp.locked", "MANAGER", "ADMIN");
        String sub = idpSubject(id);
        IDP.roles.put(sub, new java.util.ArrayList<>(List.of("ADMIN")));
        leftBehind(id, "left behind", 5);

        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread action = new Thread(() -> tx.executeWithoutResult(s -> {
            jdbc.queryForList("SELECT id FROM employee WHERE id = ?::uuid FOR UPDATE", id);
            locked.countDown();
            try { release.await(30, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }));
        action.start();
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
        try {
            jobs.sync();
            assertThat(repairRows(id)).isEqualTo(1);
            assertThat(IDP.roles.get(sub)).containsExactly("ADMIN");
        } finally {
            release.countDown();
            action.join(10_000);
        }
        jobs.sync();
        assertThat(IDP.roles.get(sub)).containsExactly("MANAGER");
    }
}
