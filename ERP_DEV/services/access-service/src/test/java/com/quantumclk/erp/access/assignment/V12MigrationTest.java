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

/** 2.2-R6b plan §3.4, §4 item 1 (D-454, D-455): V12 adds temporary_grant, the source of temporary per-person permissions. */
class V12MigrationTest {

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

    static UUID employee(String username) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO employee (id, first_name, last_name, email, username, mobile_e164, job_role, status,
                                      created_by, updated_by, created_at, updated_at)
                VALUES (?, 'T', 'P', ?, ?, ?, 'SALES_EXECUTIVE', 'ACTIVE', gen_random_uuid(), gen_random_uuid(), now(), now())""",
                id, username + "@example.test", username, "+9193" + String.format("%08d", Math.abs(username.hashCode()) % 100000000));
        return id;
    }

    static UUID grant(UUID employee, String permission, String status, UUID requestedBy, UUID decidedBy, int hours, boolean period) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO temporary_grant (id, employee_id, permission, kind, duration_hours, reason, requested_by, requested_at,
                                             status, decided_by, starts_at, expires_at)
                VALUES (?, ?, ?, 'DIRECT', ?, 'Covers the membership desk', ?, now(), ?, ?, ?, ?)""",
                id, employee, permission, hours, requestedBy, status, decidedBy,
                period ? java.sql.Timestamp.from(java.time.Instant.now()) : null,
                period ? java.sql.Timestamp.from(java.time.Instant.now().plusSeconds(3600L * hours)) : null);
        return id;
    }

    @Test
    void aGrantIsStoredWithItsReasonAndPeriod() {
        UUID e = employee("v12.ok");
        UUID g = grant(e, "memberships.read_all", "ACTIVE", UUID.randomUUID(), null, 24, true);
        assertThat(jdbc.queryForObject("SELECT status || ' ' || permission || ' ' || duration_hours FROM temporary_grant WHERE id = ?",
                String.class, g)).isEqualTo("ACTIVE memberships.read_all 24");
    }

    @Test
    void oneOpenGrantPerEmployeeAndPermission() {   // PENDING, FAILED and ACTIVE are open
        UUID e = employee("v12.open");
        grant(e, "audit.read", "PENDING", UUID.randomUUID(), null, 4, false);
        assertThatThrownBy(() -> grant(e, "audit.read", "ACTIVE", UUID.randomUUID(), null, 4, true))
                .isInstanceOf(DataIntegrityViolationException.class);
        grant(e, "memberships.verify", "ACTIVE", UUID.randomUUID(), null, 4, true);   // another permission is fine
        UUID e2 = employee("v12.closed");
        grant(e2, "audit.read", "REVOKED", UUID.randomUUID(), null, 4, true);
        grant(e2, "audit.read", "EXPIRED", UUID.randomUUID(), null, 4, true);
        grant(e2, "audit.read", "ACTIVE", UUID.randomUUID(), null, 4, true);          // closed ones don't count
        UUID e3 = employee("v12.failed");
        grant(e3, "audit.read", "FAILED", UUID.randomUUID(), UUID.randomUUID(), 4, false);
        assertThatThrownBy(() -> grant(e3, "audit.read", "PENDING", UUID.randomUUID(), null, 4, false))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theRequesterNeverDecides() {   // D-444, as role_request
        UUID e = employee("v12.own");
        UUID same = UUID.randomUUID();
        assertThatThrownBy(() -> grant(e, "audit.read", "ACTIVE", same, same, 4, true)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void badRowsAreRefused() {
        UUID e = employee("v12.bad");
        assertThatThrownBy(() -> grant(e, "audit.read", "ACTIVE", UUID.randomUUID(), null, 0, true))
                .isInstanceOf(DataIntegrityViolationException.class);                         // at least one hour
        assertThatThrownBy(() -> grant(e, "audit.read", "MAYBE", UUID.randomUUID(), null, 4, false))
                .isInstanceOf(DataIntegrityViolationException.class);                         // unknown status
        assertThatThrownBy(() -> grant(e, "audit.read", "ACTIVE", UUID.randomUUID(), null, 4, false))
                .isInstanceOf(DataIntegrityViolationException.class);                         // ACTIVE needs its period
        assertThatThrownBy(() -> grant(UUID.randomUUID(), "audit.read", "PENDING", UUID.randomUUID(), null, 4, false))
                .isInstanceOf(DataIntegrityViolationException.class);                         // unknown employee
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO temporary_grant (id, employee_id, permission, kind, duration_hours, reason, requested_by, requested_at, status)
                VALUES (gen_random_uuid(), ?, 'audit.read', 'SOMETIMES', 4, 'r', gen_random_uuid(), now(), 'PENDING')""", e))
                .isInstanceOf(DataIntegrityViolationException.class);                         // unknown kind
    }
}
