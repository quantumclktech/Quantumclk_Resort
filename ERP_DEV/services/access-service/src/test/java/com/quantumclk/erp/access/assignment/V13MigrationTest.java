package com.quantumclk.erp.access.assignment;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 2.3-M5 plan §3.5 (D-481): V13 lets job_role, the role rules and role requests hold HOUSEKEEPING_SUPERVISOR and HOUSEKEEPER; ADMIN with roles.assign gives both; other values stay refused; rows untouched. */
class V13MigrationTest {

    static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:18.7");
    static JdbcTemplate jdbc;
    static final UUID BEFORE = UUID.randomUUID();

    @BeforeAll
    static void migrateToV12ThenAddAnEmployeeThenV13() {
        PG.start();
        var ds = new DriverManagerDataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
        jdbc = new JdbcTemplate(ds);
        Flyway.configure().dataSource(ds).target("12").load().migrate();
        employee(BEFORE, "before.v13", "SALES_EXECUTIVE");
        Flyway.configure().dataSource(ds).load().migrate();
    }

    @AfterAll
    static void stop() {
        PG.stop();
    }

    static void employee(UUID id, String username, String role) {
        jdbc.update("""
                INSERT INTO employee (id, first_name, last_name, email, username, mobile_e164, job_role, status,
                                      created_by, updated_by, created_at, updated_at)
                VALUES (?, 'A', 'B', ?, ?, ?, ?, 'INVITED', gen_random_uuid(), gen_random_uuid(), now(), now())""",
                id, username + "@example.test", username, "+9198" + String.format("%08d", Math.abs(username.hashCode()) % 100_000_000), role);
    }

    @Test
    void theTwoNewRolesAreAccepted() {
        employee(UUID.randomUUID(), "hk.sup.v13", "HOUSEKEEPING_SUPERVISOR");
        employee(UUID.randomUUID(), "hk.v13", "HOUSEKEEPER");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employee WHERE username IN ('hk.sup.v13', 'hk.v13')", Integer.class)).isEqualTo(2);
    }

    @Test
    void rolesAssignGivesBothAndNothingElseDoes() {
        assertThat(jdbc.queryForList("SELECT giver_permission || ':' || mode FROM role_assignment_rule WHERE target_role IN ('HOUSEKEEPING_SUPERVISOR', 'HOUSEKEEPER') ORDER BY target_role",
                String.class)).containsExactly("roles.assign:GIVE", "roles.assign:GIVE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM role_assignment_rule", Integer.class)).isEqualTo(12);
    }

    @Test
    void aRoleRequestMayNameThem() {
        UUID id = UUID.randomUUID();
        employee(id, "hk.req.v13", "HOUSEKEEPER");
        jdbc.update("""
                INSERT INTO role_request (id, employee_id, from_role, to_role, kind, reason, requested_by, requested_at, status, expires_at)
                VALUES (gen_random_uuid(), ?, 'HOUSEKEEPER', 'HOUSEKEEPING_SUPERVISOR', 'REQUEST', 'test', gen_random_uuid(), now(), 'PENDING', now() + interval '1 day')""", id);
    }

    @Test
    void otherValuesAreStillRefused() {
        assertThatThrownBy(() -> employee(UUID.randomUUID(), "reception.v13", "RECEPTION")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void existingRowsAreUntouched() {
        assertThat(jdbc.queryForObject("SELECT job_role FROM employee WHERE id = ?", String.class, BEFORE)).isEqualTo("SALES_EXECUTIVE");
    }
}
