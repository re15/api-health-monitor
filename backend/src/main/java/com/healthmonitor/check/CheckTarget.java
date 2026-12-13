package com.healthmonitor.check;

/** What to call and how to judge the response. */
public record CheckTarget(String url, String method, Integer expectedStatus, String keyword, int timeoutMs) {
}
