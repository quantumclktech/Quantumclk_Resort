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

/** 2.2-R6a-F1 plan §3.3, §4 test 10 (D-449): V11 adds identity_repair, one row per employee, no foreign key on purpose. */
class V11MigrationTest {

    static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:18.7");
    static JdbcTemplate jdbc;

    @BeforeAll
    static void migrate() {
        PG.start();
        var ds = new DriverManagerDataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
        jdbc = new JdbcTemplate(ds);
        Flyway.configure().dataSource(ds).load().migrate();
    }

    @AfterAll
    static void stop() {
        PG.stop();
    }

    @Test
    void oneRowPerEmployeeWithAReason() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO identity_repair (employee_id, reason) VALUES (?, 'test')", id);
        assertThat(jdbc.queryForObject("SELECT requested_at IS NOT NULL FROM identity_repair WHERE employee_id = ?", Boolean.class, id)).isTrue();
        assertThatThrownBy(() -> jdbc.update("INSERT INTO identity_repair (employee_id, reason) VALUES (?, 'again')", id))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO identity_repair (employee_id, reason) VALUES (?, NULL)", UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void noForeignKeySoAnInsertNeverWaitsForTheEmployeeRowLock() {
        // The row is written in its own transaction while the admin action holds the employee row (FOR UPDATE); a
        // foreign key check would need FOR KEY SHARE on that row and wait for the action: a deadlock.
        Integer fks = jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.table_constraints
                WHERE table_name = 'identity_repair' AND constraint_type = 'FOREIGN KEY'""", Integer.class);
        assertThat(fks).isZero();
    }
}
