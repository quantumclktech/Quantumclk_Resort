package com.quantumclk.erp.events;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/**
 * Runs the relay on its own thread every {@code interval}, and deletes old sent rows once an hour (ADR-008 §3).
 * Started and stopped with the application context. Turned off with {@code erp.events.relay.enabled=false}.
 */
public final class OutboxRelayRunner implements SmartLifecycle {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelayRunner.class);

    private final OutboxRelay relay;
    private final Duration interval;
    private final Duration retention;
    private volatile ScheduledExecutorService executor;

    public OutboxRelayRunner(OutboxRelay relay, Duration interval, Duration retention) {
        this.relay = relay;
        this.interval = interval;
        this.retention = retention;
    }

    @Override
    public synchronized void start() {
        if (executor != null) return;
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "erp-events-relay");
            t.setDaemon(true);
            return t;
        });
        executor.scheduleWithFixedDelay(this::relay, 0, interval.toMillis(), TimeUnit.MILLISECONDS);
        executor.scheduleWithFixedDelay(this::cleanup, 1, 60, TimeUnit.MINUTES);
    }

    private void relay() {
        try {
            // Keep sending while full batches come back, then wait for the next tick.
            while (relay.relayOnce() > 0 && !Thread.currentThread().isInterrupted()) { /* next batch */ }
        } catch (RuntimeException e) {
            log.warn("Outbox relay run failed, will retry: {}", e.toString());
        }
    }

    private void cleanup() {
        try {
            int n = relay.deleteSentBefore(Instant.now().minus(retention));
            if (n > 0) log.info("Deleted {} sent outbox rows older than {}", n, retention);
        } catch (RuntimeException e) {
            log.warn("Outbox cleanup failed: {}", e.toString());
        }
    }

    @Override
    public synchronized void stop() {
        ScheduledExecutorService ex = executor;
        executor = null;
        if (ex == null) return;
        ex.shutdownNow();
        try {
            ex.awaitTermination(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return executor != null;
    }
}
