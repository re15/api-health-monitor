package com.healthmonitor.monitor;

import com.healthmonitor.auth.UserRepository;
import com.healthmonitor.check.UrlSafetyValidator;
import com.healthmonitor.common.BadRequestException;
import com.healthmonitor.common.NotFoundException;
import com.healthmonitor.config.AppProperties;
import com.healthmonitor.incident.IncidentRepository;
import com.healthmonitor.stats.StatsRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MonitorService {

    private static final Logger log = LoggerFactory.getLogger(MonitorService.class);
    static final int SPARKLINE_POINTS = 30;

    private final MonitorRepository monitors;
    private final UserRepository users;
    private final IncidentRepository incidents;
    private final StatsRepository stats;
    private final UrlSafetyValidator urlSafety;
    private final AppProperties.Monitor config;

    public MonitorService(MonitorRepository monitors, UserRepository users, IncidentRepository incidents,
                          StatsRepository stats, UrlSafetyValidator urlSafety, AppProperties properties) {
        this.monitors = monitors;
        this.users = users;
        this.incidents = incidents;
        this.stats = stats;
        this.urlSafety = urlSafety;
        this.config = properties.monitor();
    }

    @Transactional(readOnly = true)
    public List<MonitorDtos.MonitorCard> list(Long userId) {
        List<Monitor> owned = monitors.findByOwnerIdOrderByNameAsc(userId);
        List<Long> ids = owned.stream().map(Monitor::getId).toList();
        Instant since = Instant.now().minus(Duration.ofHours(24));
        Map<Long, StatsRepository.Summary> summaries = stats.summaries(ids, since);
        Map<Long, List<StatsRepository.RecentCheck>> recent = stats.recent(ids, since, SPARKLINE_POINTS);
        return owned.stream().map(m -> {
            StatsRepository.Summary s = summaries.get(m.getId());
            return new MonitorDtos.MonitorCard(MonitorDtos.MonitorResponse.from(m),
                    s == null ? null : s.uptimePercent(),
                    s == null || s.avgLatencyMs() == null ? null : (double) Math.round(s.avgLatencyMs()),
                    recent.getOrDefault(m.getId(), List.of()));
        }).toList();
    }

    @Transactional(readOnly = true)
    public MonitorDtos.MonitorResponse get(Long userId, Long monitorId) {
        return MonitorDtos.MonitorResponse.from(requireOwned(userId, monitorId));
    }

    @Transactional(readOnly = true)
    public Monitor requireOwned(Long userId, Long monitorId) {
        return monitors.findByIdAndOwnerId(monitorId, userId)
                .orElseThrow(() -> new NotFoundException("Monitor " + monitorId + " not found"));
    }

    @Transactional
    public MonitorDtos.MonitorResponse create(Long userId, MonitorDtos.MonitorRequest request) {
        if (monitors.countByOwnerId(userId) >= config.maxMonitorsPerUser()) {
            throw new BadRequestException("You can have at most " + config.maxMonitorsPerUser() + " monitors");
        }
        Monitor monitor = new Monitor();
        monitor.setOwner(users.getReferenceById(userId));
        apply(monitor, request);
        monitor.setNextCheckAt(Instant.now());
        Monitor saved = monitors.save(monitor);
        log.info("User {} created monitor {} for {}", userId, saved.getId(), saved.getUrl());
        return MonitorDtos.MonitorResponse.from(saved);
    }

    @Transactional
    public MonitorDtos.MonitorResponse update(Long userId, Long monitorId, MonitorDtos.MonitorRequest request) {
        Monitor monitor = requireOwned(userId, monitorId);
        boolean targetChanged = !monitor.getUrl().equals(request.url().trim())
                || !monitor.getHttpMethod().equals(method(request))
                || !java.util.Objects.equals(monitor.getExpectedStatus(), request.expectedStatus())
                || !java.util.Objects.equals(monitor.getKeyword(), blankToNull(request.keyword()));
        apply(monitor, request);
        if (targetChanged) {
            // Old results describe a different check; start fresh and close any open incident.
            closeOpenIncident(monitorId);
            monitor.resetState();
        }
        return MonitorDtos.MonitorResponse.from(monitor);
    }

    @Transactional
    public void delete(Long userId, Long monitorId) {
        monitors.delete(requireOwned(userId, monitorId));
    }

    @Transactional
    public MonitorDtos.MonitorResponse pause(Long userId, Long monitorId) {
        Monitor monitor = requireOwned(userId, monitorId);
        monitor.setEnabled(false);
        monitor.setStatus(MonitorStatus.PAUSED);
        closeOpenIncident(monitorId);
        return MonitorDtos.MonitorResponse.from(monitor);
    }

    @Transactional
    public MonitorDtos.MonitorResponse resume(Long userId, Long monitorId) {
        Monitor monitor = requireOwned(userId, monitorId);
        monitor.setEnabled(true);
        monitor.resetState();
        return MonitorDtos.MonitorResponse.from(monitor);
    }

    private void closeOpenIncident(Long monitorId) {
        incidents.findByMonitorIdAndResolvedAtIsNull(monitorId).ifPresent(i -> i.setResolvedAt(Instant.now()));
    }

    private void apply(Monitor monitor, MonitorDtos.MonitorRequest request) {
        if (request.intervalSeconds() < config.minIntervalSeconds()) {
            throw new BadRequestException("intervalSeconds must be at least " + config.minIntervalSeconds());
        }
        if (request.timeoutMs() >= request.intervalSeconds() * 1000) {
            throw new BadRequestException("timeoutMs must be shorter than the check interval");
        }
        urlSafety.validate(request.url());
        if (request.webhookUrl() != null && !request.webhookUrl().isBlank()) {
            if (!request.webhookUrl().trim().startsWith("https://")) {
                throw new BadRequestException("webhookUrl must use https://");
            }
            urlSafety.validate(request.webhookUrl());
        }
        monitor.setName(request.name().trim());
        monitor.setUrl(request.url().trim());
        monitor.setHttpMethod(method(request));
        monitor.setExpectedStatus(request.expectedStatus());
        monitor.setKeyword(blankToNull(request.keyword()));
        monitor.setIntervalSeconds(request.intervalSeconds());
        monitor.setTimeoutMs(request.timeoutMs());
        monitor.setFailureThreshold(request.failureThreshold() == null ? 2 : request.failureThreshold());
        monitor.setPublicVisible(request.publicVisible() == null || request.publicVisible());
        monitor.setAlertEmail(blankToNull(request.alertEmail()));
        monitor.setWebhookUrl(blankToNull(request.webhookUrl()));
    }

    private static String method(MonitorDtos.MonitorRequest request) {
        return request.method() == null ? "GET" : request.method();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
