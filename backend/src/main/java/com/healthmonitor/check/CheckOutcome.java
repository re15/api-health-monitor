package com.healthmonitor.check;

import java.time.Instant;

public record CheckOutcome(
        Instant checkedAt,
        boolean success,
        Integer statusCode,
        Integer latencyMs,
        String error,
        Instant sslExpiresAt) {

    static CheckOutcome failure(Instant at, Integer statusCode, Integer latencyMs, String error, Instant ssl) {
        return new CheckOutcome(at, false, statusCode, latencyMs, truncate(error), ssl);
    }

    static String truncate(String text) {
        return text == null || text.length() <= 500 ? text : text.substring(0, 497) + "...";
    }
}
