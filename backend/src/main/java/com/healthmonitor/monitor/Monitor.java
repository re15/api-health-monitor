package com.healthmonitor.monitor;

import com.healthmonitor.auth.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "monitors")
@Getter
@Setter
@NoArgsConstructor
public class Monitor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id")
    private User owner;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String url;

    @Column(name = "http_method", nullable = false)
    private String httpMethod = "GET";

    @Column(name = "expected_status")
    private Integer expectedStatus;

    private String keyword;

    @Column(name = "interval_seconds", nullable = false)
    private int intervalSeconds;

    @Column(name = "timeout_ms", nullable = false)
    private int timeoutMs;

    @Column(name = "failure_threshold", nullable = false)
    private int failureThreshold = 2;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "public_visible", nullable = false)
    private boolean publicVisible = true;

    @Column(name = "alert_email")
    private String alertEmail;

    @Column(name = "webhook_url")
    private String webhookUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MonitorStatus status = MonitorStatus.PENDING;

    @Column(name = "consecutive_failures", nullable = false)
    private int consecutiveFailures;

    @Column(name = "last_checked_at")
    private Instant lastCheckedAt;

    @Column(name = "last_latency_ms")
    private Integer lastLatencyMs;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "next_check_at", nullable = false)
    private Instant nextCheckAt;

    @Column(name = "ssl_expires_at")
    private Instant sslExpiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Forget previous results' state: used when the target changes or monitoring resumes. */
    public void resetState() {
        status = enabled ? MonitorStatus.PENDING : MonitorStatus.PAUSED;
        consecutiveFailures = 0;
        lastError = null;
        nextCheckAt = Instant.now();
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        if (nextCheckAt == null) {
            nextCheckAt = createdAt;
        }
    }
}
