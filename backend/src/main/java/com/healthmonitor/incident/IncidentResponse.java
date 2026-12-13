package com.healthmonitor.incident;

import java.time.Instant;

public record IncidentResponse(
        Long id,
        Long monitorId,
        String monitorName,
        Instant startedAt,
        Instant resolvedAt,
        boolean open,
        long durationSeconds,
        String cause,
        int failedChecks) {

    public static IncidentResponse from(Incident i) {
        return new IncidentResponse(i.getId(), i.getMonitor().getId(), i.getMonitor().getName(), i.getStartedAt(),
                i.getResolvedAt(), i.isOpen(), i.duration().toSeconds(), i.getCause(), i.getFailedChecks());
    }
}
