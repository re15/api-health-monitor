package com.healthmonitor.alert;

import java.time.Duration;
import java.time.Instant;

public record AlertEvent(
        Type type,
        Long monitorId,
        String monitorName,
        String url,
        String cause,
        Instant at,
        Duration downtime,
        String alertEmail,
        String webhookUrl) {

    public enum Type { DOWN, RECOVERED }

    public String summary() {
        if (type == Type.DOWN) {
            return "🔴 " + monitorName + " is DOWN: " + cause;
        }
        long minutes = downtime == null ? 0 : Math.max(1, downtime.toMinutes());
        return "🟢 " + monitorName + " is back UP after " + minutes + " min";
    }
}
