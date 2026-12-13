package com.healthmonitor.alert;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthmonitor.check.UrlSafetyValidator;
import com.healthmonitor.config.AppProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Sends incident alerts by email (when SMTP is configured) and to a webhook. The webhook payload
 * carries both "text" (Slack) and "content" (Discord) so either can be used without an adapter.
 * Alert failures are logged and never affect monitoring.
 */
@Service
public class AlertService {

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);

    private final ObjectProvider<JavaMailSender> mailSender;
    private final UrlSafetyValidator urlSafety;
    private final ObjectMapper mapper;
    private final String fromAddress;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public AlertService(ObjectProvider<JavaMailSender> mailSender, UrlSafetyValidator urlSafety,
                        ObjectMapper mapper, AppProperties properties) {
        this.mailSender = mailSender;
        this.urlSafety = urlSafety;
        this.mapper = mapper;
        this.fromAddress = properties.alerts().fromAddress();
    }

    @Async("alertExecutor")
    public void send(AlertEvent event) {
        log.info("Alert: {}", event.summary());
        if (event.alertEmail() != null && !event.alertEmail().isBlank()) {
            sendEmail(event);
        }
        if (event.webhookUrl() != null && !event.webhookUrl().isBlank()) {
            sendWebhook(event);
        }
    }

    void sendEmail(AlertEvent event) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            log.info("Email alerts not configured (set MAIL_HOST); skipping email for monitor {}", event.monitorId());
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(event.alertEmail());
            message.setSubject(event.summary());
            message.setText(event.summary() + "\n\nURL: " + event.url() + "\nTime: " + event.at()
                    + (event.cause() != null ? "\nCause: " + event.cause() : "") + "\n\n— API Health Monitor");
            sender.send(message);
        } catch (RuntimeException ex) {
            log.warn("Failed to send alert email for monitor {}: {}", event.monitorId(), ex.getMessage());
        }
    }

    void sendWebhook(AlertEvent event) {
        try {
            URI uri = urlSafety.validate(event.webhookUrl());
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("text", event.summary());
            payload.put("content", event.summary());
            payload.put("event", event.type().name());
            payload.put("monitorId", event.monitorId());
            payload.put("monitor", event.monitorName());
            payload.put("url", event.url());
            payload.put("cause", event.cause());
            payload.put("timestamp", event.at().toString());
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                    .build();
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 300) {
                log.warn("Webhook for monitor {} answered HTTP {}", event.monitorId(), response.statusCode());
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (Exception ex) {
            log.warn("Failed to call webhook for monitor {}: {}", event.monitorId(), ex.getMessage());
        }
    }
}
