package com.healthmonitor.check;

import com.healthmonitor.config.AppProperties;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Deletes raw check results older than the retention window (default 30 days) every night. */
@Component
public class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);

    private final CheckResultRepository results;
    private final int retentionDays;

    public RetentionJob(CheckResultRepository results, AppProperties properties) {
        this.results = results;
        this.retentionDays = properties.monitor().retentionDays();
    }

    @Scheduled(cron = "${app.monitor.retention-cron:0 15 3 * * *}")
    @Transactional
    public int purgeOldResults() {
        int deleted = results.deleteOlderThan(Instant.now().minus(Duration.ofDays(retentionDays)));
        log.info("Retention: deleted {} check results older than {} days", deleted, retentionDays);
        return deleted;
    }
}
