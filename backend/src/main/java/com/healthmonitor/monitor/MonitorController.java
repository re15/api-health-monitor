package com.healthmonitor.monitor;

import com.healthmonitor.auth.AuthUtils;
import com.healthmonitor.check.CheckResultResponse;
import com.healthmonitor.check.CheckRunner;
import com.healthmonitor.common.NotFoundException;
import com.healthmonitor.incident.IncidentResponse;
import com.healthmonitor.stats.StatsRange;
import com.healthmonitor.stats.StatsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/monitors")
@Tag(name = "Monitors")
public class MonitorController {

    private final MonitorService monitorService;
    private final StatsService statsService;
    private final CheckRunner checkRunner;

    public MonitorController(MonitorService monitorService, StatsService statsService, CheckRunner checkRunner) {
        this.monitorService = monitorService;
        this.statsService = statsService;
        this.checkRunner = checkRunner;
    }

    @GetMapping
    @Operation(summary = "My monitors with 24h uptime, average latency and a sparkline")
    public List<MonitorDtos.MonitorCard> list(@AuthenticationPrincipal Jwt jwt) {
        return monitorService.list(AuthUtils.userId(jwt));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MonitorDtos.MonitorResponse create(@AuthenticationPrincipal Jwt jwt,
                                              @Valid @RequestBody MonitorDtos.MonitorRequest request) {
        return monitorService.create(AuthUtils.userId(jwt), request);
    }

    @GetMapping("/{id}")
    public MonitorDtos.MonitorResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return monitorService.get(AuthUtils.userId(jwt), id);
    }

    @PutMapping("/{id}")
    public MonitorDtos.MonitorResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                              @Valid @RequestBody MonitorDtos.MonitorRequest request) {
        return monitorService.update(AuthUtils.userId(jwt), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        monitorService.delete(AuthUtils.userId(jwt), id);
    }

    @PostMapping("/{id}/pause")
    public MonitorDtos.MonitorResponse pause(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return monitorService.pause(AuthUtils.userId(jwt), id);
    }

    @PostMapping("/{id}/resume")
    public MonitorDtos.MonitorResponse resume(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return monitorService.resume(AuthUtils.userId(jwt), id);
    }

    @PostMapping("/{id}/check")
    @Operation(summary = "Run a check right now and return its result")
    public CheckResultResponse checkNow(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        monitorService.requireOwned(AuthUtils.userId(jwt), id);
        return checkRunner.run(id).map(CheckResultResponse::from)
                .orElseThrow(() -> new NotFoundException("Monitor " + id + " not found"));
    }

    @GetMapping("/{id}/stats")
    @Operation(summary = "Uptime, average and p95 latency, and a bucketed latency series")
    public StatsService.MonitorStats stats(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                           @RequestParam(defaultValue = "24h") String range) {
        return statsService.stats(AuthUtils.userId(jwt), id, StatsRange.parse(range));
    }

    @GetMapping("/{id}/checks")
    @Operation(summary = "Raw check results, newest first")
    public StatsService.CheckPage checks(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size,
                                         @RequestParam(defaultValue = "false") boolean failuresOnly) {
        return statsService.checks(AuthUtils.userId(jwt), id, page, size, failuresOnly);
    }

    @GetMapping("/{id}/incidents")
    public List<IncidentResponse> incidents(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return statsService.incidents(AuthUtils.userId(jwt), id);
    }
}
