package com.healthmonitor.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Cors cors, Demo demo, Monitor monitor, Alerts alerts) {

    public record Jwt(String secret, long expiryMinutes) {
    }

    public record Cors(List<String> allowedOrigins) {
    }

    public record Demo(boolean enabled) {
    }

    public record Monitor(
            boolean schedulerEnabled,
            long dispatchIntervalMs,
            int batchSize,
            int workerThreads,
            int minIntervalSeconds,
            int maxMonitorsPerUser,
            int retentionDays,
            boolean allowPrivateTargets,
            String userAgent) {
    }

    public record Alerts(String fromAddress) {
    }
}
