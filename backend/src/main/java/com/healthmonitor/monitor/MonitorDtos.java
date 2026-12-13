package com.healthmonitor.monitor;

import com.healthmonitor.stats.StatsRepository;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

public final class MonitorDtos {

    private MonitorDtos() {
    }

    public record MonitorRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 2048) String url,
            @Pattern(regexp = "GET|HEAD|POST", message = "must be GET, HEAD or POST") String method,
            @Min(100) @Max(599) Integer expectedStatus,
            @Size(max = 200) String keyword,
            @NotNull @Max(86_400) Integer intervalSeconds,
            @NotNull @Min(500) @Max(30_000) Integer timeoutMs,
            @Min(1) @Max(10) Integer failureThreshold,
            Boolean publicVisible,
            @Email @Size(max = 255) String alertEmail,
            @Size(max = 2048) String webhookUrl) {
    }

    public record MonitorResponse(
            Long id,
            String name,
            String url,
            String method,
            Integer expectedStatus,
            String keyword,
            int intervalSeconds,
            int timeoutMs,
            int failureThreshold,
            boolean enabled,
            boolean publicVisible,
            String alertEmail,
            String webhookUrl,
            MonitorStatus status,
            int consecutiveFailures,
            Instant lastCheckedAt,
            Integer lastLatencyMs,
            String lastError,
            Instant nextCheckAt,
            Instant sslExpiresAt,
            Long sslDaysLeft,
            Instant createdAt) {

        public static MonitorResponse from(Monitor m) {
            Long sslDays = m.getSslExpiresAt() == null ? null
                    : Duration.between(Instant.now(), m.getSslExpiresAt()).toDays();
            return new MonitorResponse(m.getId(), m.getName(), m.getUrl(), m.getHttpMethod(), m.getExpectedStatus(),
                    m.getKeyword(), m.getIntervalSeconds(), m.getTimeoutMs(), m.getFailureThreshold(), m.isEnabled(),
                    m.isPublicVisible(), m.getAlertEmail(), m.getWebhookUrl(), m.getStatus(),
                    m.getConsecutiveFailures(), m.getLastCheckedAt(), m.getLastLatencyMs(), m.getLastError(),
                    m.getNextCheckAt(), m.getSslExpiresAt(), sslDays, m.getCreatedAt());
        }
    }

    /** Dashboard card: the monitor plus its last-24h numbers and a sparkline. */
    public record MonitorCard(
            MonitorResponse monitor,
            Double uptime24h,
            Double avgLatencyMs24h,
            List<StatsRepository.RecentCheck> recent) {
    }
}
