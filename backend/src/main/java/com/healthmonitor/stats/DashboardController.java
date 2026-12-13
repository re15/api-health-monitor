package com.healthmonitor.stats;

import com.healthmonitor.auth.AuthUtils;
import com.healthmonitor.incident.IncidentRepository;
import com.healthmonitor.incident.IncidentResponse;
import com.healthmonitor.monitor.Monitor;
import com.healthmonitor.monitor.MonitorRepository;
import com.healthmonitor.monitor.MonitorStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Dashboard")
public class DashboardController {

    private final MonitorRepository monitors;
    private final IncidentRepository incidents;
    private final StatsRepository stats;

    public DashboardController(MonitorRepository monitors, IncidentRepository incidents, StatsRepository stats) {
        this.monitors = monitors;
        this.incidents = incidents;
        this.stats = stats;
    }

    public record DashboardSummary(Map<MonitorStatus, Long> byStatus, long total, long openIncidents,
                                   Double uptime24h, Long checks24h) {
    }

    @GetMapping("/dashboard")
    @Transactional(readOnly = true)
    @Operation(summary = "Counts by status, open incidents and overall 24h uptime")
    public DashboardSummary dashboard(@AuthenticationPrincipal Jwt jwt) {
        Long userId = AuthUtils.userId(jwt);
        List<Monitor> owned = monitors.findByOwnerIdOrderByNameAsc(userId);
        Map<MonitorStatus, Long> byStatus = owned.stream()
                .collect(Collectors.groupingBy(Monitor::getStatus, Collectors.counting()));
        var summaries = stats.summaries(owned.stream().map(Monitor::getId).toList(),
                Instant.now().minus(Duration.ofHours(24))).values();
        long total = summaries.stream().mapToLong(StatsRepository.Summary::total).sum();
        long ok = summaries.stream().mapToLong(StatsRepository.Summary::successful).sum();
        Double uptime = total == 0 ? null : Math.round(ok * 10000.0 / total) / 100.0;
        return new DashboardSummary(byStatus, owned.size(), incidents.countOpenForOwner(userId), uptime, total);
    }

    @GetMapping("/incidents")
    @Transactional(readOnly = true)
    @Operation(summary = "Recent incidents across all my monitors")
    public List<IncidentResponse> recentIncidents(@AuthenticationPrincipal Jwt jwt) {
        return incidents.findRecentForOwner(AuthUtils.userId(jwt), PageRequest.of(0, 50)).stream()
                .map(IncidentResponse::from).toList();
    }
}
