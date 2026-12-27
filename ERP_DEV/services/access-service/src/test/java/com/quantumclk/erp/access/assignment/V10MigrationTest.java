package com.quantumclk.erp.access.assignment;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 2.2-R6a plan §3.2, §3.3, §4 (D-442, D-444, D-447): V10 adds role_assignment_rule with its seed and role_request. */
class V10MigrationTest {

    static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:18.7");
    static JdbcTemplate jdbc;

    @BeforeAll
    static void migrate() {
        PG.start();
        var ds = new DriverManagerDataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
        jdbc = new JdbcTemplate(ds);
        Flyway.configure().dataSource(ds).target("10").load().migrate();   // the V10 seed as it was; later versions add rows (V13)
    }

    @AfterAll
    static void stop() {
        PG.stop();
    }

    @Test
    void theSeedIsTheApprovedDefaultTable() {   // D-447
        List<String> rows = jdbc.queryForList("""
                SELECT giver_permission || ' ' || mode || ' ' || target_role FROM role_assignment_rule
                WHERE active ORDER BY giver_permission, mode, target_role""", String.class);
        assertThat(rows).containsExactly(
                "employees.manage GIVE SALES_EXECUTIVE",
                "employees.manage_sales GIVE SALES_EXECUTIVE",
                "roles.assign GIVE ADMIN",
                "roles.assign GIVE MANAGER",
                "roles.assign GIVE MEMBERSHIP",
                "roles.assign GIVE SALES_ADMIN",
                "roles.assign GIVE SALES_EXECUTIVE",
                "roles.request REQUEST MEMBERSHIP",
                "roles.request REQUEST SALES_ADMIN",
                "roles.request REQUEST SALES_EXECUTIVE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM role_assignment_rule WHERE reason IS NULL OR changed_at IS NULL", Integer.class)).isZero();
    }

    @Test
    void ruleValuesAreChecked() {
        assertThatThrownBy(() -> rule("roles.assign", "RECEPTION", "GIVE")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> rule("roles.assign", "MANAGER", "MAYBE")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> rule("roles.assign", "MANAGER", "GIVE")).isInstanceOf(DataIntegrityViolationException.class);   // one row per pair
    }

    @Test
    void aRequestCannotBeDecidedByItsRequester() {   // D-444
        UUID employee = employee("v10.target");
        UUID requester = UUID.randomUUID();
        UUID id = request(employee, requester, "PENDING");
        assertThatThrownBy(() -> jdbc.update("UPDATE role_request SET status = 'APPROVED', decided_by = ?, decided_at = now() WHERE id = ?",
                requester, id)).isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("UPDATE role_request SET status = 'APPROVED', decided_by = ?, decided_at = now() WHERE id = ?", UUID.randomUUID(), id);
    }

    @Test
    void onePendingRequestPerEmployee() {   // D-444
        UUID employee = employee("v10.pending");
        request(employee, UUID.randomUUID(), "PENDING");
        assertThatThrownBy(() -> request(employee, UUID.randomUUID(), "PENDING")).isInstanceOf(DataIntegrityViolationException.class);
        request(employee, UUID.randomUUID(), "REJECTED");   // finished ones don't count
    }

    @Test
    void requestValuesAreChecked() {
        UUID employee = employee("v10.values");
        assertThatThrownBy(() -> request(employee, UUID.randomUUID(), "LATER")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO role_request (id, employee_id, from_role, to_role, kind, reason, requested_by, requested_at, status, expires_at)
                VALUES (gen_random_uuid(), ?, 'SALES_EXECUTIVE', 'RECEPTION', 'REQUEST', 'A good reason', gen_random_uuid(), now(), 'PENDING', now())""",
                employee)).isInstanceOf(DataIntegrityViolationException.class);
    }

    static void rule(String permission, String role, String mode) {
        jdbc.update("""
                INSERT INTO role_assignment_rule (id, giver_permission, target_role, mode, active, reason, changed_at)
                VALUES (gen_random_uuid(), ?, ?, ?, true, 'test', now())""", permission, role, mode);
    }

    static UUID request(UUID employee, UUID requester, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO role_request (id, employee_id, from_role, to_role, kind, reason, requested_by, requested_at, status, expires_at)
                VALUES (?, ?, 'SALES_EXECUTIVE', 'SALES_ADMIN', 'REQUEST', 'Covers the sales desk', ?, now(), ?, now() + interval '7 days')""",
                id, employee, requester, status);
        return id;
    }

    static UUID employee(String username) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO employee (id, first_name, last_name, email, username, mobile_e164, job_role, status,
                                      created_by, updated_by, created_at, updated_at)
                VALUES (?, 'A', 'B', ?, ?, ?, 'SALES_EXECUTIVE', 'INVITED', gen_random_uuid(), gen_random_uuid(), now(), now())""",
                id, username + "@example.test", username, "+9195" + String.format("%08d", Math.abs(username.hashCode()) % 100_000_000));
        return id;
    }
}
