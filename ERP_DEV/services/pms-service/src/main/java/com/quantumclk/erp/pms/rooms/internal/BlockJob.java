package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.internal.BlockDtos.JobView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * The room block job (2.3-M4 plan §3.3, D-474). Every 5 minutes: start planned blocks on their first day and end running
 * blocks after their last day, catching up on everything due. A Postgres session advisory lock keeps it to one run at a
 * time; each block is its own transaction and re-checked under its row lock, so a run that dies half-way is finished by
 * the next one and nothing is done twice. No new dependency (no ShedLock).
 */
@Component
class BlockJob {
    private static final Logger log = LoggerFactory.getLogger(BlockJob.class);
    private static final long LOCK = 0x524f4f4d424c4bL;   // "ROOMBLK"

    record Result(int activated, int released) {
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final BlockService blocks;
    private final Clock clock;
    private final boolean enabled;
    private volatile JobView last = new JobView(null, 0, 0, null);

    BlockJob(JdbcTemplate jdbc, TransactionTemplate tx, BlockService blocks, Clock clock,
             @Value("${erp.pms.block-job.enabled:true}") boolean enabled) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.blocks = blocks;
        this.clock = clock;
        this.enabled = enabled;
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT5M")
    void scheduled() {
        if (enabled) run(LocalDate.now(clock));
    }

    /** One run for the resort date {@code today}; another run already in progress → nothing (0, 0). */
    Result run(LocalDate today) {
        Result r = jdbc.execute((ConnectionCallback<Result>) con -> {
            if (!lock(con, "SELECT pg_try_advisory_lock(?)")) return null;
            try {
                String[] error = {null};
                int activated = each(blocks.dueToStart(today), today, blocks::start, error);
                int released = each(blocks.dueToEnd(today), today, blocks::end, error);
                last = new JobView(clock.instant(), activated, released, error[0]);
                if (activated + released > 0 || error[0] != null)
                    log.info("Room block job for {}: {} started, {} ended{}", today, activated, released,
                            error[0] == null ? "" : ", last error: " + error[0]);
                return new Result(activated, released);
            } finally {
                lock(con, "SELECT pg_advisory_unlock(?)");
            }
        });
        return r == null ? new Result(0, 0) : r;
    }

    JobView last() {
        return last;
    }

    private int each(Iterable<UUID> ids, LocalDate today, BiPredicate<UUID, LocalDate> step, String[] error) {
        int n = 0;
        for (UUID id : ids) {
            try {
                if (Boolean.TRUE.equals(tx.execute(s -> step.test(id, today)))) n++;
            } catch (RuntimeException e) {   // one bad block must not stop the others; the next run retries it
                error[0] = "Block " + id + ": " + e.getMessage();
                log.warn("Room block job: block {} failed", id, e);
            }
        }
        return n;
    }

    private static boolean lock(java.sql.Connection con, String sql) throws java.sql.SQLException {
        try (PreparedStatement st = con.prepareStatement(sql)) {
            st.setLong(1, LOCK);
            try (ResultSet rs = st.executeQuery()) {
                return rs.next() && rs.getBoolean(1);
            }
        }
    }
}
