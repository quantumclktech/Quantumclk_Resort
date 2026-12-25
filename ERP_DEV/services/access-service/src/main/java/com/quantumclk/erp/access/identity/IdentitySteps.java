package com.quantumclk.erp.access.identity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

/**
 * Runs the Auth0 calls of one admin action in order and, when one fails, puts the earlier changes back (2.2-R6a-F1;
 * D-448, D-449; Q-219). The caller orders the calls so the protective one comes first (logout before a role, scope or
 * OTP change), so stopping after any call never leaves a person with more access than before.
 *
 * <p>An undo is registered <em>before</em> its call runs: a call that stops halfway (replaceJobRole removes the old role,
 * then adds the new one) is undone too. Undoing is safe to repeat, as every {@link IdentityAdmin} method is.
 */
public final class IdentitySteps {

    private static final Logger log = LoggerFactory.getLogger(IdentitySteps.class);

    /** The action failed; {@code undone} says whether every earlier change was put back. */
    public static final class Failed extends IdentityAdmin.Unavailable {
        private final boolean undone;

        Failed(IdentityAdmin.Unavailable cause, boolean undone) {
            super(cause.getMessage(), cause.getCause());
            this.undone = undone;
        }

        public boolean undone() { return undone; }
    }

    private final Deque<Runnable> undos = new ArrayDeque<>();

    private IdentitySteps() { }

    /** A call with nothing to undo (logout: ending sessions takes no access away that must come back). */
    public void call(Runnable call) {
        call.run();
    }

    /** A call that changes the account, with the call that puts the earlier state back. */
    public void change(Runnable call, Runnable undo) {
        undos.push(undo);
        call.run();
    }

    /**
     * Runs the steps. On a failure the registered undos run newest first; then the failure is thrown again, as
     * {@link Failed} when Auth0 refused or couldn't be reached.
     */
    public static void run(Consumer<IdentitySteps> steps) {
        IdentitySteps s = new IdentitySteps();
        try {
            steps.accept(s);
        } catch (RuntimeException e) {
            boolean undone = s.undoAll();
            if (e instanceof IdentityAdmin.Unavailable u) throw new Failed(u, undone);
            throw e;
        }
    }

    private boolean undoAll() {
        boolean all = true;
        while (!undos.isEmpty()) {
            try {
                undos.pop().run();
            } catch (RuntimeException ex) {
                all = false;
                log.warn("Could not put an earlier identity change back: {}", ex.getMessage());
            }
        }
        return all;
    }
}
