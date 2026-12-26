package com.quantumclk.erp.access.employee;

import com.quantumclk.erp.access.identity.IdentitySteps;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The {@code identity_repair} record (2.2-R6a-F1 plan §3.3; D-449; Q-219): written before an action's first changing
 * Auth0 call, so a failed undo or a crash leaves it behind for the sync job ({@link AssignmentService#repairIdentity}).
 */
@Component
public class IdentityRepairs {

    /** A row this young may belong to an action still running: the job leaves it alone. */
    static final String DUE = "requested_at < now() - interval '1 minute'";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate own;

    IdentityRepairs(JdbcTemplate jdbc, PlatformTransactionManager txm) {
        this.jdbc = jdbc;
        this.own = new TransactionTemplate(txm);
        this.own.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Runs the Auth0 steps of one action inside a repair record. The record is committed first in its own transaction;
     * it is deleted with the caller's transaction when the steps succeed, at once when every change was put back, and
     * kept when the undo failed too. A record left by an earlier failure is never deleted here: only the job clears it.
     */
    public void around(UUID employeeId, String reason, Consumer<IdentitySteps> steps) {
        boolean mine = Boolean.TRUE.equals(own.execute(s -> jdbc.update(
                "INSERT INTO identity_repair (employee_id, reason) VALUES (?, ?) ON CONFLICT (employee_id) DO NOTHING",
                employeeId, reason.length() > 300 ? reason.substring(0, 300) : reason) == 1));
        try {
            IdentitySteps.run(steps);
        } catch (IdentitySteps.Failed f) {
            if (mine && f.undone()) own.executeWithoutResult(s -> delete(employeeId));
            throw f;
        }
        if (mine) delete(employeeId);   // in the caller's transaction: kept if that rolls back, so the job sets Auth0 back
    }

    /** Asks the sync job to set this employee's Auth0 account back to access_db, in its own transaction (kept on rollback). */
    void request(UUID employeeId, String reason) {
        own.executeWithoutResult(s -> jdbc.update(
                "INSERT INTO identity_repair (employee_id, reason) VALUES (?, ?) ON CONFLICT (employee_id) DO NOTHING", employeeId, reason));
    }

    List<UUID> due(int limit) {
        return jdbc.queryForList("SELECT employee_id FROM identity_repair WHERE " + DUE + " ORDER BY requested_at LIMIT ?", UUID.class, limit);
    }

    String reason(UUID employeeId) {
        List<String> r = jdbc.queryForList("SELECT reason FROM identity_repair WHERE employee_id = ?", String.class, employeeId);
        return r.isEmpty() ? null : r.getFirst();
    }

    void delete(UUID employeeId) {
        jdbc.update("DELETE FROM identity_repair WHERE employee_id = ?", employeeId);
    }
}
