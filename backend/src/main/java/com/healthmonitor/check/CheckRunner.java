package com.healthmonitor.check;

import com.healthmonitor.alert.AlertEvent;
import com.healthmonitor.alert.AlertService;
import com.healthmonitor.incident.Incident;
import com.healthmonitor.incident.IncidentRepository;
import com.healthmonitor.monitor.Monitor;
import com.healthmonitor.monitor.MonitorRepository;
import com.healthmonitor.monitor.MonitorStatus;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs one check for a monitor: the HTTP call happens outside any transaction (it can take
 * seconds), then the result, the monitor's state and any incident change are written atomically.
 * Alerts are sent only after that transaction commits.
 */
@Service
public class CheckRunner {

    private static final Logger log = LoggerFactory.getLogger(CheckRunner.class);

    private final MonitorRepository monitors;
    private final CheckResultRepository results;
    private final IncidentRepository incidents;
    private final HttpChecker checker;
    private final AlertService alertService;
    private final TransactionTemplate tx;

    public CheckRunner(MonitorRepository monitors, CheckResultRepository results, IncidentRepository incidents,
                       HttpChecker checker, AlertService alertService, TransactionTemplate tx) {
        this.monitors = monitors;
        this.results = results;
        this.incidents = incidents;
        this.checker = checker;
        this.alertService = alertService;
        this.tx = tx;
    }

    public Optional<CheckOutcome> run(Long monitorId) {
        Optional<CheckTarget> target = tx.execute(status -> monitors.findById(monitorId)
                .map(m -> new CheckTarget(m.getUrl(), m.getHttpMethod(), m.getExpectedStatus(), m.getKeyword(),
                        m.getTimeoutMs())));
        if (target == null || target.isEmpty()) {
            return Optional.empty(); // deleted in the meantime
        }
        CheckOutcome outcome = checker.check(target.get());
        AlertEvent event = tx.execute(status -> record(monitorId, outcome));
        if (event != null) {
            alertService.send(event);
        }
        return Optional.of(outcome);
    }

    /** Persists the outcome and applies the status transition. Returns an alert to send, if any. */
    AlertEvent record(Long monitorId, CheckOutcome outcome) {
        Monitor monitor = monitors.findLockedById(monitorId).orElse(null);
        if (monitor == null) {
            return null;
        }
        results.save(CheckResult.of(monitor, outcome));
        monitor.setLastCheckedAt(outcome.checkedAt());
        monitor.setLastLatencyMs(outcome.latencyMs());
        monitor.setLastError(outcome.error());
        if (outcome.sslExpiresAt() != null) {
            monitor.setSslExpiresAt(outcome.sslExpiresAt());
        }
        if (!monitor.isEnabled()) {
            return null; // paused while the check was running: keep the result, change nothing else
        }

        int failures = outcome.success() ? 0 : monitor.getConsecutiveFailures() + 1;
        monitor.setConsecutiveFailures(failures);
        StatusTransition transition = StatusTransition.evaluate(monitor.getStatus(), outcome.success(),
                failures, monitor.getFailureThreshold());

        switch (transition) {
            case WENT_DOWN -> {
                monitor.setStatus(MonitorStatus.DOWN);
                incidents.save(new Incident(monitor, outcome.checkedAt(), outcome.error(), failures));
                log.info("Monitor {} ({}) is DOWN: {}", monitor.getId(), monitor.getName(), outcome.error());
                return alert(AlertEvent.Type.DOWN, monitor, outcome, null);
            }
            case STILL_DOWN -> incidents.findByMonitorIdAndResolvedAtIsNull(monitorId)
                    .ifPresent(i -> i.setFailedChecks(i.getFailedChecks() + 1));
            case RECOVERED -> {
                monitor.setStatus(MonitorStatus.UP);
                Duration downtime = incidents.findByMonitorIdAndResolvedAtIsNull(monitorId).map(i -> {
                    i.setResolvedAt(outcome.checkedAt());
                    return i.duration();
                }).orElse(null);
                log.info("Monitor {} ({}) RECOVERED", monitor.getId(), monitor.getName());
                return alert(AlertEvent.Type.RECOVERED, monitor, outcome, downtime);
            }
            case NONE -> {
                if (outcome.success()) {
                    monitor.setStatus(MonitorStatus.UP);
                }
            }
        }
        return null;
    }

    private static AlertEvent alert(AlertEvent.Type type, Monitor m, CheckOutcome outcome, Duration downtime) {
        return new AlertEvent(type, m.getId(), m.getName(), m.getUrl(), outcome.error(), outcome.checkedAt(),
                downtime, m.getAlertEmail(), m.getWebhookUrl());
    }
}
