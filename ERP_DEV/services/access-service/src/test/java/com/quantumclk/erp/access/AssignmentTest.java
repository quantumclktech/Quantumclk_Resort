package com.quantumclk.erp.access;

import com.quantumclk.erp.access.assignment.Property;
import com.quantumclk.erp.access.security.StepUp;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 2.2-R3 plan §3.4, §4: departments on create, the department change (mover rule D-226/D-425), the copy of the scope in
 * Auth0 (FakeIdentity) and the sync job. Seed data from V8: property GHR with 9 departments.
 */
class AssignmentTest extends IdentityStack {

    @BeforeAll
    static void anotherInactivePropertyWithItsOwnDepartment(@org.springframework.beans.factory.annotation.Autowired org.springframework.jdbc.core.JdbcTemplate jdbc) {
        // INACTIVE so GHR stays the only active property for the other tests (scope-less test tokens fall back to it).
        jdbc.update("""
                INSERT INTO property (id, code, name, status, created_at) VALUES ('00000000-0000-4000-8000-0000000000aa', 'OTHERP', 'Other', 'INACTIVE', now())
                ON CONFLICT DO NOTHING""");
        jdbc.update("""
                INSERT INTO department (id, property_id, code, name, status, created_at)
                VALUES (gen_random_uuid(), '00000000-0000-4000-8000-0000000000aa', 'OTHER_ONLY', 'Other only', 'ACTIVE', now())
                ON CONFLICT DO NOTHING""");
        jdbc.update("""
                INSERT INTO department (id, property_id, code, name, status, created_at)
                VALUES (gen_random_uuid(), ?, 'CLOSED_DEPT', 'Closed', 'INACTIVE', now()) ON CONFLICT DO NOTHING""", Property.GHR_ID);
    }

    private ResultActions create(String username, String extraJson) throws Exception {
        String body = """
                {"firstName":"Dev","lastName":"Rao","email":"%s@example.test","username":"%s","mobile":"+9197%08d","pan":"%s"%s}"""
                .formatted(username, username, Math.abs(username.hashCode()) % 100000000, TestSupport.pan(username), extraJson);
        return mvc.perform(post("/api/v1/admin/employees").header("Authorization", ADMIN_TOKEN)
                .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(body));
    }

    private String created(String username, String extraJson) throws Exception {
        String r = create(username, extraJson).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    private ResultActions change(String id, String token, String json) throws Exception {
        return mvc.perform(put("/api/v1/admin/employees/" + id + "/assignment").header("Authorization", token)
                .contentType("application/json").content(json));
    }

    /** An existing employee in any job role, linked to the fake Auth0, with a primary department (as V8 would leave it). */
    private String existing(String username, String role, String department) {
        UUID id = UUID.randomUUID();
        String sub = "auth0|" + id.toString().replace("-", "").substring(0, 24);
        jdbc.update("""
                INSERT INTO employee (id, idp_subject, first_name, last_name, email, username, mobile_e164, job_role, status,
                                      created_by, updated_by, created_at, updated_at)
                VALUES (?, ?, 'Old', 'Hand', ?, ?, ?, ?, 'ACTIVE', gen_random_uuid(), gen_random_uuid(), now(), now())""",
                id, sub, username + "@example.test", username, "+9196" + String.format("%08d", Math.abs(username.hashCode()) % 100000000), role);
        jdbc.update("""
                INSERT INTO employee_assignment (id, employee_id, property_id, department_id, is_primary, assigned_at)
                SELECT gen_random_uuid(), ?, property_id, id, true, now() FROM department WHERE property_id = ? AND code = ?""",
                id, Property.GHR_ID, department);
        IDP.roles.put(sub, new java.util.ArrayList<>(List.of(role)));
        return id.toString();
    }

    private List<String> pushed(String id) {
        return IDP.scopes.get(idpSubject(id));
    }

    @Test
    void createWithoutADepartmentGivesTheSalesExecutiveSalesAndPushesTheScope() throws Exception {
        String id = created("dept.default", "");
        mvc.perform(get("/api/v1/admin/employees/" + id).header("Authorization", ADMIN_TOKEN))
                .andExpect(jsonPath("$.property").value("GHR"))
                .andExpect(jsonPath("$.departments", contains("SALES")));
        assertThat(pushed(id)).containsExactly("GHR", "SALES");
        assertThat(jdbc.queryForObject("SELECT scope_synced_at >= scope_changed_at FROM employee WHERE id = ?::uuid", Boolean.class, id)).isTrue();
        assertThat(jdbc.queryForObject("""
                SELECT after_json::text FROM audit_event WHERE entity_id = ?::uuid AND action = 'EMPLOYEE_ASSIGNMENT_CHANGED'""", String.class, id))
                .contains("\"GHR\"").contains("\"SALES\"");
    }

    @Test
    void createWithExtraDepartmentsKeepsThePrimaryFirst() throws Exception {
        create("dept.extra", ",\"primaryDepartment\":\"SALES\",\"departments\":[\"MEMBERSHIP\",\"SALES\",\"SPA\"]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.departments", contains("SALES", "MEMBERSHIP", "SPA")));
    }

    @Test
    void unknownInactiveOtherPropertyAndNotAllowedDepartmentsAre400() throws Exception {
        create("dept.bad1", ",\"primaryDepartment\":\"NOPE\"").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.primaryDepartment").exists());
        create("dept.bad2", ",\"departments\":[\"CLOSED_DEPT\"]").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.departments").exists());
        create("dept.bad3", ",\"departments\":[\"OTHER_ONLY\"]").andExpect(status().isBadRequest())   // another property's
                .andExpect(jsonPath("$.fields.departments").exists());
        create("dept.bad4", ",\"primaryDepartment\":\"HOUSEKEEPING\"").andExpect(status().isBadRequest())   // no Sales Executive there
                .andExpect(jsonPath("$.fields.primaryDepartment").value("A Sales Executive can't have Housekeeping as main department."));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employee WHERE username LIKE 'dept.bad%'", Integer.class)).isZero();
    }

    @Test
    void theDepartmentListIsTheCallersPropertysActiveDepartments() throws Exception {
        mvc.perform(get("/api/v1/admin/departments").header("Authorization", ADMIN_TOKEN)).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", hasItems("FRONT_OFFICE", "SALES", "ADMIN", "HOUSEKEEPING")))
                .andExpect(jsonPath("$[*].code", not(hasItem("CLOSED_DEPT"))))
                .andExpect(jsonPath("$[*].code", not(hasItem("OTHER_ONLY"))))
                .andExpect(jsonPath("$[0].name").value("Accounts"));   // by name
        mvc.perform(get("/api/v1/admin/departments").header("Authorization", token(List.of("SALES_EXECUTIVE"), List.of("memberships.register"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void aDepartmentChangeNeedsAReasonAndAFreshOtp() throws Exception {
        String id = created("dept.otp", "");
        String noOtp = "Bearer " + TestSupport.sign(TestSupport.claims(ADMIN, List.of("ADMIN"),
                List.of("employees.read", "employees.manage", "roles.assign")).claim(StepUp.MFA_TIME_CLAIM, null).build());
        change(id, noOtp, "{\"primaryDepartment\":\"SALES\",\"departments\":[\"SPA\"],\"reason\":\"x\"}")
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        change(id, ADMIN_TOKEN, "{\"primaryDepartment\":\"SALES\",\"departments\":[\"SPA\"]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("A reason is required."));
        change(id, token(List.of("MANAGER"), List.of("employees.read")), "{\"primaryDepartment\":\"SALES\",\"reason\":\"x\"}")
                .andExpect(status().isForbidden());
        assertThat(pushed(id)).containsExactly("GHR", "SALES");   // nothing changed
    }

    @Test
    void addingADepartmentPushesTheScopeEndsSessionsAndIsAudited() throws Exception {
        String id = created("dept.add", "");
        String sub = idpSubject(id);
        change(id, ADMIN_TOKEN, "{\"primaryDepartment\":\"SALES\",\"departments\":[\"MEMBERSHIP\"],\"reason\":\"Covers memberships\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departments", contains("SALES", "MEMBERSHIP")))
                .andExpect(jsonPath("$.jobRole").value("SALES_EXECUTIVE"));
        assertThat(pushed(id)).containsExactly("GHR", "SALES", "MEMBERSHIP");
        assertThat(IDP.loggedOut).contains(sub);
        assertThat(jdbc.queryForObject("""
                SELECT reason FROM audit_event WHERE entity_id = ?::uuid AND action = 'EMPLOYEE_ASSIGNMENT_CHANGED' AND reason IS NOT NULL""",
                String.class, id)).isEqualTo("Covers memberships");

        // The same set again changes nothing: no Auth0 call, no new session end.
        int calls = IDP.calls.size();
        change(id, ADMIN_TOKEN, "{\"primaryDepartment\":\"SALES\",\"departments\":[\"MEMBERSHIP\"],\"reason\":\"again\"}").andExpect(status().isOk());
        assertThat(IDP.calls).hasSize(calls);
    }

    @Test
    void aMainDepartmentWithoutAnyJobRoleIs409() throws Exception {
        String id = created("dept.hk", "");   // Accounts: still no job role (Housekeeping has two since 2.3-M5)
        change(id, ADMIN_TOKEN, "{\"primaryDepartment\":\"ACCOUNTS\",\"reason\":\"x\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_ROLE_FOR_DEPARTMENT"));
    }

    @Test
    void moverRuleAMainDepartmentThatNeedsAnotherRoleMustCarryIt() throws Exception {   // D-425
        String id = created("dept.mover", "");
        change(id, ADMIN_TOKEN, "{\"primaryDepartment\":\"ADMIN\",\"reason\":\"x\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROLE_REQUIRED"));
        // Since R6a an Admin may give MANAGER (D-442), so a move into ADMIN that carries it goes through.
        change(id, ADMIN_TOKEN, "{\"primaryDepartment\":\"ADMIN\",\"role\":\"MANAGER\",\"reason\":\"x\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.jobRole").value("MANAGER"));
        change(id, ADMIN_TOKEN, "{\"primaryDepartment\":\"SALES\",\"role\":\"MANAGER\",\"reason\":\"x\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROLE_NOT_ALLOWED_IN_DEPARTMENT"));
    }

    @Test
    void moverRuleAManagerMovedToSalesLosesTheOldRole() throws Exception {   // D-226
        String id = existing("gm.mover", "MANAGER", "ADMIN");
        String sub = idpSubject(id);
        change(id, ADMIN_TOKEN, "{\"primaryDepartment\":\"SALES\",\"reason\":\"Moves to sales\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROLE_REQUIRED"));
        // Without roles.assign the role part is refused.
        String manageOnly = token(List.of("ADMIN"), List.of("employees.read", "employees.manage"));
        change(id, manageOnly, "{\"primaryDepartment\":\"SALES\",\"role\":\"SALES_EXECUTIVE\",\"reason\":\"Moves to sales\"}")
                .andExpect(status().isForbidden());

        change(id, ADMIN_TOKEN, "{\"primaryDepartment\":\"SALES\",\"role\":\"SALES_EXECUTIVE\",\"reason\":\"Moves to sales\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.jobRole").value("SALES_EXECUTIVE"))
                .andExpect(jsonPath("$.departments", contains("SALES")));
        assertThat(IDP.roles.get(sub)).containsExactly("SALES_EXECUTIVE");
        assertThat(pushed(id)).containsExactly("GHR", "SALES");
        assertThat(IDP.loggedOut).contains(sub);
        assertThat(jdbc.queryForList("SELECT action FROM audit_event WHERE entity_id = ?::uuid ORDER BY occurred_at", String.class, id))
                .containsExactlyInAnyOrder("EMPLOYEE_ROLE_CHANGED", "EMPLOYEE_ASSIGNMENT_CHANGED");
    }

    @Test
    void anAdminCannotMoveThemselvesOutOfTheAdminRole() throws Exception {
        String id = existing("admin.self", "ADMIN", "ADMIN");
        UUID sub = UUID.randomUUID();
        jdbc.update("UPDATE employee SET idp_subject = ? WHERE id = ?::uuid", sub.toString(), id);
        String self = "Bearer " + TestSupport.sign(TestSupport.claims(sub, List.of("ADMIN"),
                List.of("employees.read", "employees.manage", "roles.assign")).build());
        change(id, self, "{\"primaryDepartment\":\"SALES\",\"role\":\"SALES_EXECUTIVE\",\"reason\":\"x\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("You can't remove your own administrator role."));
        // Adding an extra department to yourself is fine.
        change(id, self, "{\"primaryDepartment\":\"ADMIN\",\"departments\":[\"ACCOUNTS\"],\"reason\":\"Also accounts\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.departments", contains("ADMIN", "ACCOUNTS")));
    }

    @Test
    void whileAuth0IsDownADepartmentChangeChangesNothing() throws Exception {
        String id = created("dept.down", "");
        IDP.down = true;
        change(id, ADMIN_TOKEN, "{\"primaryDepartment\":\"SALES\",\"departments\":[\"SPA\"],\"reason\":\"x\"}")
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("UPSTREAM_FAILED"));
        IDP.down = false;
        mvc.perform(get("/api/v1/admin/employees/" + id).header("Authorization", ADMIN_TOKEN))
                .andExpect(jsonPath("$.departments", contains("SALES")));
    }

    @Test
    void theSyncJobPushesChangedScopesOnceAndRetriesAfterAnOutage() throws Exception {   // ScopeSyncJob, plan §4
        String id = existing("sync.user", "SALES_EXECUTIVE", "SALES");
        jdbc.update("UPDATE employee SET scope_changed_at = now(), scope_synced_at = NULL WHERE id = ?::uuid", id);
        String sub = idpSubject(id);

        IDP.down = true;
        jobs.sync();
        IDP.down = false;
        assertThat(IDP.scopes).doesNotContainKey(sub);
        assertThat(jdbc.queryForObject("SELECT scope_synced_at FROM employee WHERE id = ?::uuid", java.sql.Timestamp.class, id)).isNull();

        jobs.sync();
        assertThat(IDP.scopes.get(sub)).containsExactly("GHR", "SALES");
        long pushes = IDP.calls.stream().filter(("setScope:" + sub)::equals).count();
        jobs.sync();   // already in step: not pushed again
        assertThat(IDP.calls.stream().filter(("setScope:" + sub)::equals).count()).isEqualTo(pushes);
    }

    @Test
    void anEmployeeWithoutAnAuth0AccountYetChangesInTheErpAndIsPushedOnceLinked() throws Exception {
        IDP.down = true;
        String r = create("dept.pending", "").andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        IDP.down = false;
        String id = JSON.readTree(r).get("id").asString();
        assertThat(JSON.readTree(r).get("departments").get(0).asString()).isEqualTo("SALES");

        change(id, ADMIN_TOKEN, "{\"primaryDepartment\":\"SALES\",\"departments\":[\"SPA\"],\"reason\":\"x\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.departments", contains("SALES", "SPA")));
        jobs.sync();   // provisions the account, then pushes the scope
        assertThat(pushed(id)).containsExactly("GHR", "SALES", "SPA");
    }
}
