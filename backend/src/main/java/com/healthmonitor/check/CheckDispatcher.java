package com.healthmonitor.check;

import com.healthmonitor.config.AppProperties;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every few seconds, claims the monitors that are due and hands them to the worker pool.
 * Claiming moves next_check_at forward in the same statement and uses FOR UPDATE SKIP LOCKED,
 * so several app instances can run side by side without checking the same monitor twice.
 */
@Component
@ConditionalOnProperty(name = "app.monitor.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class CheckDispatcher {

    private static final Logger log = LoggerFactory.getLogger(CheckDispatcher.class);

    static final String CLAIM_DUE_SQL = """
            UPDATE monitors m
               SET next_check_at = now() + make_interval(secs => m.interval_seconds)
             WHERE m.id IN (SELECT id FROM monitors
                             WHERE enabled AND next_check_at <= now()
                             ORDER BY next_check_at
                             LIMIT ?
                             FOR UPDATE SKIP LOCKED)
            RETURNING m.id
            """;

    private final JdbcTemplate jdbc;
    private final CheckRunner runner;
    private final ThreadPoolTaskExecutor checkExecutor;
    private final int batchSize;

    public CheckDispatcher(JdbcTemplate jdbc, CheckRunner runner, ThreadPoolTaskExecutor checkExecutor,
                           AppProperties properties) {
        this.jdbc = jdbc;
        this.runner = runner;
        this.checkExecutor = checkExecutor;
        this.batchSize = properties.monitor().batchSize();
    }

    @Scheduled(fixedDelayString = "${app.monitor.dispatch-interval-ms:5000}", initialDelay = 3000)
    public void dispatchDueChecks() {
        List<Long> due = claimDue();
        if (!due.isEmpty()) {
            log.debug("Dispatching {} checks", due.size());
        }
        for (Long id : due) {
            checkExecutor.execute(() -> {
                try {
                    runner.run(id);
                } catch (RuntimeException ex) {
                    log.error("Check for monitor {} failed unexpectedly", id, ex);
                }
            });
        }
    }

    @Transactional
    public List<Long> claimDue() {
        return jdbc.queryForList(CLAIM_DUE_SQL, Long.class, batchSize);
    }
}
