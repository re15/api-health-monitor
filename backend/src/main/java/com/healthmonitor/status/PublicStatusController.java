package com.healthmonitor.status;

import com.healthmonitor.auth.User;
import com.healthmonitor.auth.UserRepository;
import com.healthmonitor.common.NotFoundException;
import com.healthmonitor.incident.IncidentRepository;
import com.healthmonitor.incident.IncidentResponse;
import com.healthmonitor.monitor.Monitor;
import com.healthmonitor.monitor.MonitorRepository;
import com.healthmonitor.monitor.MonitorStatus;
import com.healthmonitor.stats.StatsRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public status page: names and health only. Monitored URLs are never exposed here. */
@RestController
@RequestMapping("/api/public/status")
@Tag(name = "Public status page")
public class PublicStatusController {

    static final int DAYS = 30;

    private final UserRepository users;
    private final MonitorRepository monitors;
    private final IncidentRepository incidents;
    private final StatsRepository stats;

    public PublicStatusController(UserRepository users, MonitorRepository monitors, IncidentRepository incidents,
                                  StatsRepository stats) {
        this.users = users;
        this.monitors = monitors;
        this.incidents = incidents;
        this.stats = stats;
    }

    public record DayBar(LocalDate date, Double uptimePercent) {
    }

    public record PublicMonitor(String name, MonitorStatus status, Double uptime30d, List<DayBar> days) {
    }

    public record StatusPage(String title, String overall, Instant generatedAt, List<PublicMonitor> monitors,
                             List<IncidentResponse> recentIncidents) {
    }

    @GetMapping("/{slug}")
    @SecurityRequirements
    @Transactional(readOnly = true)
    @Operation(summary = "Public status page (no login needed)")
    public StatusPage get(@PathVariable String slug) {
        User owner = users.findByStatusSlug(slug)
                .orElseThrow(() -> new NotFoundException("Status page not found"));
        List<Monitor> visible = monitors.findByOwnerIdAndPublicVisibleTrueOrderByNameAsc(owner.getId());
        List<Long> ids = visible.stream().map(Monitor::getId).toList();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Instant since = today.minusDays(DAYS - 1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Map<Long, List<StatsRepository.DayStat>> daily = stats.daily(ids, since);
        Map<Long, StatsRepository.Summary> summaries = stats.summaries(ids, since);

        List<PublicMonitor> items = visible.stream().map(m -> {
            Map<LocalDate, StatsRepository.DayStat> byDay = daily.getOrDefault(m.getId(), List.of()).stream()
                    .collect(Collectors.toMap(StatsRepository.DayStat::day, Function.identity()));
            List<DayBar> bars = new ArrayList<>();
            for (int i = DAYS - 1; i >= 0; i--) {
                LocalDate day = today.minusDays(i);
                StatsRepository.DayStat d = byDay.get(day);
                bars.add(new DayBar(day, d == null || d.total() == 0 ? null
                        : Math.round(d.successful() * 10000.0 / d.total()) / 100.0));
            }
            StatsRepository.Summary s = summaries.get(m.getId());
            return new PublicMonitor(m.getName(), m.getStatus(), s == null ? null : s.uptimePercent(), bars);
        }).toList();

        List<IncidentResponse> recent = incidents
                .findRecentPublicForOwner(owner.getId(), PageRequest.of(0, 10)).stream()
                .filter(i -> i.getStartedAt().isAfter(Instant.now().minus(Duration.ofDays(DAYS))))
                .map(IncidentResponse::from)
                // Raw error text can reveal host names or internals: keep it off the public page.
                .map(i -> new IncidentResponse(i.id(), null, i.monitorName(), i.startedAt(), i.resolvedAt(),
                        i.open(), i.durationSeconds(), null, i.failedChecks()))
                .toList();
        return new StatusPage(owner.getDisplayName() + " status", overall(items), Instant.now(), items, recent);
    }

    static String overall(List<PublicMonitor> monitors) {
        long down = monitors.stream().filter(m -> m.status() == MonitorStatus.DOWN).count();
        if (down == 0) {
            return "OPERATIONAL";
        }
        return down == monitors.size() ? "MAJOR_OUTAGE" : "PARTIAL_OUTAGE";
    }
}
