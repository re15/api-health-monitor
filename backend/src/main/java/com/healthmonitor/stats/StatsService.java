package com.healthmonitor.stats;

import com.healthmonitor.check.CheckResultRepository;
import com.healthmonitor.check.CheckResultResponse;
import com.healthmonitor.incident.IncidentRepository;
import com.healthmonitor.incident.IncidentResponse;
import com.healthmonitor.monitor.MonitorService;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StatsService {

    private final MonitorService monitorService;
    private final StatsRepository stats;
    private final CheckResultRepository results;
    private final IncidentRepository incidents;

    public StatsService(MonitorService monitorService, StatsRepository stats, CheckResultRepository results,
                        IncidentRepository incidents) {
        this.monitorService = monitorService;
        this.stats = stats;
        this.results = results;
        this.incidents = incidents;
    }

    public record MonitorStats(
            String range,
            long checks,
            long failedChecks,
            Double uptimePercent,
            Double avgLatencyMs,
            Double p95LatencyMs,
            List<StatsRepository.SeriesPoint> series) {
    }

    public record CheckPage(List<CheckResultResponse> items, int page, int totalPages, long totalItems) {
    }

    @Transactional(readOnly = true)
    public MonitorStats stats(Long userId, Long monitorId, StatsRange range) {
        monitorService.requireOwned(userId, monitorId);
        Instant since = Instant.now().minus(range.window());
        StatsRepository.Summary s = stats.summaries(List.of(monitorId), since).get(monitorId);
        List<StatsRepository.SeriesPoint> series = stats.series(monitorId, since, range.bucket());
        if (s == null) {
            return new MonitorStats(range.label(), 0, 0, null, null, null, series);
        }
        return new MonitorStats(range.label(), s.total(), s.total() - s.successful(), s.uptimePercent(),
                round(s.avgLatencyMs()), round(s.p95LatencyMs()), series);
    }

    @Transactional(readOnly = true)
    public CheckPage checks(Long userId, Long monitorId, int page, int size, boolean failuresOnly) {
        monitorService.requireOwned(userId, monitorId);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        var result = failuresOnly
                ? results.findByMonitorIdAndSuccessFalseOrderByCheckedAtDesc(monitorId, pageable)
                : results.findByMonitorIdOrderByCheckedAtDesc(monitorId, pageable);
        return new CheckPage(result.getContent().stream().map(CheckResultResponse::from).toList(),
                result.getNumber(), result.getTotalPages(), result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public List<IncidentResponse> incidents(Long userId, Long monitorId) {
        monitorService.requireOwned(userId, monitorId);
        return incidents.findByMonitorIdOrderByStartedAtDesc(monitorId, PageRequest.of(0, 50)).stream()
                .map(IncidentResponse::from).toList();
    }

    private static Double round(Double value) {
        return value == null ? null : (double) Math.round(value);
    }
}
