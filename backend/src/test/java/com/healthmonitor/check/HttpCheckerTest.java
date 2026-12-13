package com.healthmonitor.check;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Real HTTP calls against a local fake server. */
class HttpCheckerTest {

    private MockWebServer server;
    private final HttpChecker checker = new HttpChecker(new UrlSafetyValidator(true), "test-agent/1.0");

    @BeforeEach
    void start() throws IOException {
        server = new MockWebServer();
        server.start();
    }

    @AfterEach
    void stop() throws IOException {
        server.shutdown();
    }

    private CheckTarget target(String method, Integer expected, String keyword, int timeoutMs) {
        return new CheckTarget(server.url("/health").toString(), method, expected, keyword, timeoutMs);
    }

    @Test
    void successfulCheckRecordsStatusAndLatency() throws InterruptedException {
        server.enqueue(new MockResponse().setResponseCode(200).setBody("ok"));

        CheckOutcome outcome = checker.check(target("GET", null, null, 2000));

        assertThat(outcome.success()).isTrue();
        assertThat(outcome.statusCode()).isEqualTo(200);
        assertThat(outcome.latencyMs()).isNotNull().isGreaterThanOrEqualTo(0);
        assertThat(outcome.error()).isNull();
        RecordedRequest request = server.takeRequest();
        assertThat(request.getHeader("User-Agent")).isEqualTo("test-agent/1.0");
    }

    @Test
    void serverErrorIsAFailureWithReason() {
        server.enqueue(new MockResponse().setResponseCode(503));

        CheckOutcome outcome = checker.check(target("GET", null, null, 2000));

        assertThat(outcome.success()).isFalse();
        assertThat(outcome.statusCode()).isEqualTo(503);
        assertThat(outcome.error()).isEqualTo("Unexpected status 503");
    }

    @Test
    void redirectsAreNotFollowedButCountAsUp() {
        server.enqueue(new MockResponse().setResponseCode(302).setHeader("Location", "http://169.254.169.254/"));

        CheckOutcome outcome = checker.check(target("GET", null, null, 2000));

        assertThat(outcome.success()).isTrue();
        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    @Test
    void expectedStatusMustMatchExactly() {
        server.enqueue(new MockResponse().setResponseCode(200));
        server.enqueue(new MockResponse().setResponseCode(204));

        assertThat(checker.check(target("GET", 204, null, 2000)).error()).isEqualTo("Unexpected status 200 (expected 204)");
        assertThat(checker.check(target("GET", 204, null, 2000)).success()).isTrue();
    }

    @Test
    void keywordMustAppearInBody() {
        server.enqueue(new MockResponse().setBody("{\"status\":\"healthy\"}"));
        server.enqueue(new MockResponse().setBody("{\"status\":\"degraded\"}"));

        assertThat(checker.check(target("GET", null, "healthy", 2000)).success()).isTrue();
        CheckOutcome missing = checker.check(target("GET", null, "healthy", 2000));
        assertThat(missing.success()).isFalse();
        assertThat(missing.error()).contains("Keyword \"healthy\" not found");
    }

    @Test
    void slowResponseTimesOut() {
        server.enqueue(new MockResponse().setHeadersDelay(2, TimeUnit.SECONDS));

        CheckOutcome outcome = checker.check(target("GET", null, null, 500));

        assertThat(outcome.success()).isFalse();
        assertThat(outcome.error()).isEqualTo("Timed out after 500 ms");
    }

    @Test
    void headRequestsAreSupported() throws InterruptedException {
        server.enqueue(new MockResponse().setResponseCode(200));

        assertThat(checker.check(target("HEAD", null, null, 2000)).success()).isTrue();
        assertThat(server.takeRequest().getMethod()).isEqualTo("HEAD");
    }

    @Test
    void closedPortIsAConnectionFailure() throws IOException {
        int freePort;
        try (ServerSocket socket = new ServerSocket(0)) {
            freePort = socket.getLocalPort();
        }
        CheckOutcome outcome = checker.check(
                new CheckTarget("http://localhost:" + freePort + "/", "GET", null, null, 2000));

        assertThat(outcome.success()).isFalse();
        assertThat(outcome.error()).startsWith("Connection failed");
    }

    @Test
    void blockedTargetsFailWithoutAnyRequest() {
        HttpChecker strictChecker = new HttpChecker(new UrlSafetyValidator(false), "test");

        CheckOutcome outcome = strictChecker.check(new CheckTarget("http://127.0.0.1:1/", "GET", null, null, 1000));

        assertThat(outcome.success()).isFalse();
        assertThat(outcome.error()).startsWith("Blocked:");
    }
}
