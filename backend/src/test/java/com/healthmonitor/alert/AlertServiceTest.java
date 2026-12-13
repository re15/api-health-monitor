package com.healthmonitor.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthmonitor.check.UrlSafetyValidator;
import com.healthmonitor.config.AppProperties;
import java.time.Instant;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;

class AlertServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void webhookPayloadWorksForSlackAndDiscord() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(204));
            AppProperties props = new AppProperties(null, null, null, null, new AppProperties.Alerts("a@b.c"));
            AlertService service = new AlertService(mock(ObjectProvider.class), new UrlSafetyValidator(true),
                    new ObjectMapper(), props);

            service.sendWebhook(new AlertEvent(AlertEvent.Type.DOWN, 7L, "Billing API", "https://api.example.com",
                    "Unexpected status 500", Instant.parse("2026-01-01T10:00:00Z"), null, null,
                    server.url("/hook").toString()));

            RecordedRequest request = server.takeRequest();
            JsonNode body = new ObjectMapper().readTree(request.getBody().readUtf8());
            assertThat(request.getHeader("Content-Type")).isEqualTo("application/json");
            assertThat(body.get("text").asText()).isEqualTo("🔴 Billing API is DOWN: Unexpected status 500");
            assertThat(body.get("content").asText()).isEqualTo(body.get("text").asText());
            assertThat(body.get("event").asText()).isEqualTo("DOWN");
            assertThat(body.get("monitorId").asLong()).isEqualTo(7);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void missingMailConfigurationIsSkippedQuietly() {
        ObjectProvider<JavaMailSender> noMail = mock(ObjectProvider.class);
        AlertService service = new AlertService(noMail, new UrlSafetyValidator(true), new ObjectMapper(),
                new AppProperties(null, null, null, null, new AppProperties.Alerts("a@b.c")));

        service.sendEmail(new AlertEvent(AlertEvent.Type.RECOVERED, 1L, "X", "https://x", null, Instant.now(),
                null, "ops@example.com", null)); // must not throw
    }

    @Test
    void summaryMessages() {
        AlertEvent recovered = new AlertEvent(AlertEvent.Type.RECOVERED, 1L, "Search", "https://s", null,
                Instant.now(), java.time.Duration.ofMinutes(12), null, null);
        assertThat(recovered.summary()).isEqualTo("🟢 Search is back UP after 12 min");
    }
}
