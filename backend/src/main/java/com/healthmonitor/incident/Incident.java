package com.healthmonitor.incident;

import com.healthmonitor.monitor.Monitor;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "incidents")
@Getter
@Setter
@NoArgsConstructor
public class Incident {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "monitor_id")
    private Monitor monitor;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(nullable = false)
    private String cause;

    @Column(name = "failed_checks", nullable = false)
    private int failedChecks = 1;

    public Incident(Monitor monitor, Instant startedAt, String cause, int failedChecks) {
        this.monitor = monitor;
        this.startedAt = startedAt;
        this.cause = cause;
        this.failedChecks = failedChecks;
    }

    public boolean isOpen() {
        return resolvedAt == null;
    }

    public Duration duration() {
        return Duration.between(startedAt, resolvedAt == null ? Instant.now() : resolvedAt);
    }
}
