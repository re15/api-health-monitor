package com.healthmonitor.check;

import java.time.Instant;

public record CheckResultResponse(Instant checkedAt, boolean success, Integer statusCode, Integer latencyMs,
                                  String error) {

    public static CheckResultResponse from(CheckResult r) {
        return new CheckResultResponse(r.getCheckedAt(), r.isSuccess(), r.getStatusCode(), r.getLatencyMs(),
                r.getError());
    }

    public static CheckResultResponse from(CheckOutcome o) {
        return new CheckResultResponse(o.checkedAt(), o.success(), o.statusCode(), o.latencyMs(), o.error());
    }
}
