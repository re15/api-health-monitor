package com.healthmonitor.demo;

import com.healthmonitor.auth.AuthDtos;
import com.healthmonitor.auth.AuthService;
import com.healthmonitor.auth.UserRepository;
import com.healthmonitor.incident.Incident;
import com.healthmonitor.incident.IncidentRepository;
import com.healthmonitor.monitor.Monitor;
import com.healthmonitor.monitor.MonitorRepository;
import com.healthmonitor.monitor.MonitorStatus;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Demo account monitoring real, free public APIs (plus an expired-certificate and a flaky endpoint
 * to show incidents). Three days of SYNTHETIC history are generated so charts are not empty on
 * first visit; live checks start immediately afterwards. Disable with DEMO_DATA_ENABLED=false.
 */
@Component
@ConditionalOnProperty(name = "app.demo.enabled", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

    public static final String DEMO_EMAIL = "demo@healthmonitor.dev";
    public static final String DEMO_PASSWORD = "demo1234";
    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    private static final Duration HISTORY = Duration.ofDays(3);
    private static final Duration STEP = Duration.ofMinutes(15);

    private final UserRepository users;
    private final AuthService authService;
    private final MonitorRepository monitors;
    private final IncidentRepository incidents;
    private final JdbcTemplate jdbc;
    private final Random random = new Random(42);

    public DemoDataSeeder(UserRepository users, AuthService authService, MonitorRepository monitors,
                          IncidentRepository incidents, JdbcTemplate jdbc) {
        this.users = users;
        this.authService = authService;
        this.monitors = monitors;
        this.incidents = incidents;
        this.jdbc = jdbc;
    }

    private record Spec(String name, String url, String method, String keyword, int interval, int threshold,
                        int baseLatency, double failureRate, String failure) {
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.existsByEmailIgnoreCase(DEMO_EMAIL)) {
            return;
        }
        Long userId = authService.register(
                new AuthDtos.RegisterRequest(DEMO_EMAIL, DEMO_PASSWORD, "Demo Ops")).user().id();
        List<Spec> specs = List.of(
                new Spec("Open-Meteo Weather API",
                        "https://api.open-meteo.com/v1/forecast?latitude=52.52&longitude=13.41&current=temperature_2m",
                        "GET", "temperature_2m", 60, 2, 85, 0, null),
                new Spec("Frankfurter Exchange Rates", "https://api.frankfurter.dev/v1/latest",
                        "GET", "rates", 120, 2, 60, 0, null),
                new Spec("Wikipedia", "https://en.wikipedia.org/wiki/Main_Page", "HEAD", null, 300, 2, 110, 0, null),
                new Spec("GitHub API", "https://api.github.com/zen", "GET", null, 300, 2, 140, 0, null),
                new Spec("Flaky test endpoint", "https://httpbin.org/status/200,200,200,503",
                        "GET", null, 120, 2, 280, 0.12, "Unexpected status 503"),
                new Spec("Expired SSL certificate (demo)", "https://expired.badssl.com/",
                        "GET", null, 300, 1, 0, 1.0, "SSL certificate has expired or is not yet valid"));

        Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        for (Spec spec : specs) {
            Monitor m = new Monitor();
            m.setOwner(users.getReferenceById(userId));
            m.setName(spec.name());
            m.setUrl(spec.url());
            m.setHttpMethod(spec.method());
            m.setKeyword(spec.keyword());
            m.setIntervalSeconds(spec.interval());
            m.setTimeoutMs(10_000);
            m.setFailureThreshold(spec.threshold());
            m.setNextCheckAt(now);
            m = monitors.save(m);
            seedHistory(m, spec, now);
        }
        log.info("Demo data created: log in with {} / {}", DEMO_EMAIL, DEMO_PASSWORD);
    }

    private void seedHistory(Monitor monitor, Spec spec, Instant now) {
        List<Object[]> rows = new ArrayList<>();
        Instant start = now.minus(HISTORY);
        // A 45-minute outage two days ago for the weather API, to show a resolved incident.
        Instant outageStart = now.minus(Duration.ofHours(47));
        Instant outageEnd = outageStart.plus(Duration.ofMinutes(45));
        boolean weather = spec.name().startsWith("Open-Meteo");

        int failures = 0;
        Instant openIncidentStart = null;
        for (Instant t = start; t.isBefore(now); t = t.plus(STEP)) {
            boolean inOutage = weather && !t.isBefore(outageStart) && t.isBefore(outageEnd);
            boolean failed = inOutage || random.nextDouble() < spec.failureRate();
            Integer latency = failed && spec.baseLatency() == 0 ? null : Integer.valueOf(latency(spec.baseLatency(), t));
            String error = inOutage ? "Unexpected status 502" : failed ? spec.failure() : null;
            Integer status;
            if (!failed) {
                status = 200;
            } else if (spec.baseLatency() == 0) {
                status = null; // connection-level failure: no HTTP status
            } else {
                status = inOutage ? 502 : 503;
            }
            rows.add(new Object[] {monitor.getId(), Timestamp.from(t), !failed, status, latency, error});

            failures = failed ? failures + 1 : 0;
            if (failures == spec.threshold() && openIncidentStart == null) {
                openIncidentStart = t;
            }
            if (!failed && openIncidentStart != null) {
                Incident incident = new Incident(monitor, openIncidentStart, inOutage || weather
                        ? "Unexpected status 502" : spec.failure(), 2);
                incident.setResolvedAt(t);
                incidents.save(incident);
                openIncidentStart = null;
            }
        }
        jdbc.batchUpdate("INSERT INTO check_results (monitor_id, checked_at, success, status_code, latency_ms, error) "
                + "VALUES (?, ?, ?, ?, ?, ?)", rows);

        Object[] last = rows.get(rows.size() - 1);
        boolean lastOk = (Boolean) last[2];
        monitor.setLastCheckedAt(((Timestamp) last[1]).toInstant());
        monitor.setLastLatencyMs((Integer) last[4]);
        monitor.setLastError((String) last[5]);
        monitor.setConsecutiveFailures(lastOk ? 0 : failures);
        if (openIncidentStart != null) {
            incidents.save(new Incident(monitor, openIncidentStart, spec.failure(), failures));
            monitor.setStatus(MonitorStatus.DOWN);
        } else {
            monitor.setStatus(MonitorStatus.UP);
        }
    }

    /** Base latency with jitter, a daytime bump and occasional spikes. */
    private int latency(int base, Instant t) {
        int hour = t.atZone(java.time.ZoneOffset.UTC).getHour();
        double daytime = hour >= 8 && hour <= 18 ? 1.25 : 1.0;
        double spike = random.nextDouble() < 0.04 ? 2.5 + random.nextDouble() * 2 : 1.0;
        double jitter = 1 + random.nextGaussian() * 0.15;
        return (int) Math.max(5, Math.round(base * daytime * spike * jitter));
    }
}
