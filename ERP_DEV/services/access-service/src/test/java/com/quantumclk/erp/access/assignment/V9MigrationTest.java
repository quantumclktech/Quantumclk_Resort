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

/** 2.2-R5 plan §4: V9 lets employee.job_role hold SALES_ADMIN and MEMBERSHIP; other values stay refused; rows untouched. */
class V9MigrationTest {

    static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:18.7");
    static JdbcTemplate jdbc;
    static final UUID BEFORE = UUID.randomUUID();

    @BeforeAll
    static void migrateToV8ThenAddAnEmployeeThenV9() {
        PG.start();
        var ds = new DriverManagerDataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
        jdbc = new JdbcTemplate(ds);
        Flyway.configure().dataSource(ds).target("8").load().migrate();
        employee(BEFORE, "before.v9", "SALES_EXECUTIVE");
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
        employee(UUID.randomUUID(), "sales.admin.v9", "SALES_ADMIN");
        employee(UUID.randomUUID(), "membership.v9", "MEMBERSHIP");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employee WHERE job_role IN ('SALES_ADMIN', 'MEMBERSHIP')", Integer.class)).isEqualTo(2);
    }

    @Test
    void otherValuesAreStillRefused() {
        assertThatThrownBy(() -> employee(UUID.randomUUID(), "reception.v9", "RECEPTION")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void existingRowsAreUntouched() {
        assertThat(jdbc.queryForObject("SELECT job_role FROM employee WHERE id = ?", String.class, BEFORE)).isEqualTo("SALES_EXECUTIVE");
    }
}
