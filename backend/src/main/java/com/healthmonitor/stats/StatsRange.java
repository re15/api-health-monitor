package com.healthmonitor.stats;

import com.healthmonitor.common.BadRequestException;
import java.time.Duration;

/** Chart ranges and the bucket size used for each, so every chart has roughly 30-100 points. */
public enum StatsRange {
    H24("24h", Duration.ofHours(24), "15 minutes"),
    D7("7d", Duration.ofDays(7), "2 hours"),
    D30("30d", Duration.ofDays(30), "12 hours");

    private final String label;
    private final Duration window;
    private final String bucket;

    StatsRange(String label, Duration window, String bucket) {
        this.label = label;
        this.window = window;
        this.bucket = bucket;
    }

    public Duration window() {
        return window;
    }

    public String bucket() {
        return bucket;
    }

    public String label() {
        return label;
    }

    public static StatsRange parse(String value) {
        for (StatsRange r : values()) {
            if (r.label.equalsIgnoreCase(value)) {
                return r;
            }
        }
        throw new BadRequestException("range must be one of 24h, 7d, 30d");
    }
}
