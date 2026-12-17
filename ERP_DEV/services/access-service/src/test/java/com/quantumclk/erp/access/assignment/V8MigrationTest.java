package com.quantumclk.erp.access.assignment;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 2.2-R3 plan §4: V8 on a V7 database holding the three job roles gives each employee exactly one primary assignment
 * (ADMIN, MANAGER → ADMIN; SALES_EXECUTIVE → SALES, plan §9 point 1), audits it, and the new tables refuse bad rows.
 */
class V8MigrationTest {

    static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:18.7");
    static JdbcTemplate jdbc;
    static final UUID ADMIN = UUID.randomUUID(), MANAGER = UUID.randomUUID(), SALES = UUID.randomUUID(), DISABLED_SALES = UUID.randomUUID();

    @BeforeAll
    static void migrateToV7ThenAddEmployeesThenV8() {
        PG.start();
        var ds = new DriverManagerDataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
        jdbc = new JdbcTemplate(ds);
        Flyway.configure().dataSource(ds).target("7").load().migrate();
        employee(ADMIN, "admin1", "ADMIN", "ACTIVE");
        employee(MANAGER, "gm1", "MANAGER", "ACTIVE");
        employee(SALES, "rohan", "SALES_EXECUTIVE", "INVITED");
        employee(DISABLED_SALES, "former", "SALES_EXECUTIVE", "DISABLED");
        Flyway.configure().dataSource(ds).load().migrate();
    }

    @AfterAll
    static void stop() {
        PG.stop();
    }

    static void employee(UUID id, String username, String role, String status) {
        jdbc.update("""
                INSERT INTO employee (id, first_name, last_name, email, username, mobile_e164, job_role, status,
                                      created_by, updated_by, created_at, updated_at)
                VALUES (?, 'A', 'B', ?, ?, ?, ?, ?, gen_random_uuid(), gen_random_uuid(), now(), now())""",
                id, username + "@example.test", username, "+9198" + String.format("%08d", Math.abs(username.hashCode()) % 100_000_000), role, status);
    }

    @Test
    void seedsOnePropertyAndTheNinePlaceholderDepartments() {
        assertThat(jdbc.queryForObject("SELECT id FROM property WHERE code = 'GHR' AND status = 'ACTIVE'", UUID.class)).isEqualTo(Property.GHR_ID);
        assertThat(jdbc.queryForList("SELECT code FROM department WHERE property_id = ? AND status = 'ACTIVE'", String.class, Property.GHR_ID))
                .containsExactlyInAnyOrder("FRONT_OFFICE", "RESERVATIONS", "HOUSEKEEPING", "MAINTENANCE", "ACCOUNTS",
                        "MEMBERSHIP", "SALES", "SPA", "ADMIN")
                .doesNotContain("DINING", "HR");   // paid add-ons, not confirmed (D-423)
    }

    @Test
    void everyEmployeeHasExactlyOnePrimaryAssignmentByJobRole() {
        assertThat(primaryDepartments(ADMIN)).containsExactly("ADMIN");
        assertThat(primaryDepartments(MANAGER)).containsExactly("ADMIN");
        assertThat(primaryDepartments(SALES)).containsExactly("SALES");
        assertThat(primaryDepartments(DISABLED_SALES)).containsExactly("SALES");
        // Other tests here add non-primary rows; the backfill wrote primaries only, by the migration (no actor).
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employee_assignment WHERE is_primary", Integer.class)).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employee_assignment WHERE is_primary AND assigned_by IS NOT NULL", Integer.class)).isZero();
    }

    @Test
    void backfillMarksScopeAsChangedNotSyncedAndAuditsEachEmployee() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employee WHERE scope_changed_at IS NOT NULL AND scope_synced_at IS NULL", Integer.class)).isEqualTo(4);
        List<Map<String, Object>> audit = jdbc.queryForList("""
                SELECT actor_id, actor_label, after_json::text AS after FROM audit_event
                WHERE action = 'EMPLOYEE_ASSIGNMENT_CHANGED' AND entity_type = 'EMPLOYEE' AND entity_id = ?""", SALES);
        assertThat(audit).hasSize(1);
        assertThat(audit.getFirst().get("actor_id")).isNull();
        assertThat(audit.getFirst().get("actor_label")).isEqualTo("SYSTEM_MIGRATION");
        assertThat((String) audit.getFirst().get("after")).contains("\"GHR\"").contains("\"SALES\"");
    }

    @Test
    void aSecondPrimaryIsRefused() {
        UUID spa = departmentId("SPA");
        assertThatThrownBy(() -> assign(SALES, Property.GHR_ID, spa, true)).hasMessageContaining("employee_assignment_one_primary");
        assign(MANAGER, Property.GHR_ID, spa, false);   // extra, non-primary department is fine
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employee_assignment WHERE employee_id = ?", Integer.class, MANAGER)).isEqualTo(2);
    }

    @Test
    void theSameDepartmentTwiceIsRefused() {
        assertThatThrownBy(() -> assign(ADMIN, Property.GHR_ID, departmentId("ADMIN"), false))
                .hasMessageContaining("employee_assignment_employee_department_key");
    }

    @Test
    void aDepartmentOfAnotherPropertyIsRefused() {
        UUID other = UUID.randomUUID();
        jdbc.update("INSERT INTO property (id, code, name, status, created_at) VALUES (?, 'OTHER', 'Other', 'ACTIVE', now())", other);
        UUID otherSales = UUID.randomUUID();
        jdbc.update("INSERT INTO department (id, property_id, code, name, status, created_at) VALUES (?, ?, 'SALES', 'Sales', 'ACTIVE', now())", otherSales, other);
        assertThatThrownBy(() -> assign(DISABLED_SALES, Property.GHR_ID, otherSales, false)).hasMessageContaining("employee_assignment_department_fk");
    }

    @Test
    void badCodesAreRefused() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO department (id, property_id, code, name, status, created_at) VALUES (gen_random_uuid(), ?, 'front office', 'x', 'ACTIVE', now())", Property.GHR_ID))
                .hasMessageContaining("department_code_check");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO property (id, code, name, status, created_at) VALUES (gen_random_uuid(), 'ghr', 'x', 'ACTIVE', now())"))
                .hasMessageContaining("property_code_check");
    }

    static List<String> primaryDepartments(UUID employee) {
        return jdbc.queryForList("""
                SELECT d.code FROM employee_assignment a JOIN department d ON d.id = a.department_id
                WHERE a.employee_id = ? AND a.is_primary""", String.class, employee);
    }

    static UUID departmentId(String code) {
        return jdbc.queryForObject("SELECT id FROM department WHERE property_id = ? AND code = ?", UUID.class, Property.GHR_ID, code);
    }

    static void assign(UUID employee, UUID property, UUID department, boolean primary) {
        jdbc.update("INSERT INTO employee_assignment (id, employee_id, property_id, department_id, is_primary, assigned_at) VALUES (gen_random_uuid(), ?, ?, ?, ?, now())",
                employee, property, department, primary);
    }
}
