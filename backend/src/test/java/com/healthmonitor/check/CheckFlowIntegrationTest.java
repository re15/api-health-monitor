package com.healthmonitor.check;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.healthmonitor.PostgresTestBase;
import com.healthmonitor.alert.AlertEvent;
import com.healthmonitor.alert.AlertService;
import com.healthmonitor.auth.User;
import com.healthmonitor.auth.UserRepository;
import com.healthmonitor.incident.Incident;
import com.healthmonitor.incident.IncidentRepository;
import com.healthmonitor.monitor.Monitor;
import com.healthmonitor.monitor.MonitorRepository;
import com.healthmonitor.monitor.MonitorStatus;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Scheduler claim + check runner + incident lifecycle + alerts, against a real database. */
class CheckFlowIntegrationTest extends PostgresTestBase {

    @Autowired
    private CheckRunner runner;
    @Autowired
    private MonitorRepository monitors;
    @Autowired
    private IncidentRepository incidents;
    @Autowired
    private CheckResultRepository results;
    @Autowired
    private UserRepository users;
    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @MockitoBean
    private AlertService alertService;

    private MockWebServer server;
    private Monitor monitor;

    @BeforeEach
    void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
        User user = users.save(new User("flow-" + UUID.randomUUID() + "@example.com", "x", "Flow",
                "flow-" + UUID.randomUUID()));
        Monitor m = new Monitor();
        m.setOwner(user);
        m.setName("Fake API");
        m.setUrl(server.url("/health").toString());
        m.setIntervalSeconds(60);
        m.setTimeoutMs(2000);
        m.setFailureThreshold(2);
        monitor = monitors.save(m);
    }

    @AfterEach
    void tearDown() throws IOException {
        server.shutdown();
        monitors.deleteById(monitor.getId());
    }

    @Test
    void incidentOpensAfterThresholdAndResolvesOnRecovery() {
        server.enqueue(new MockResponse().setResponseCode(200));
        server.enqueue(new MockResponse().setResponseCode(500));
        server.enqueue(new MockResponse().setResponseCode(500));
        server.enqueue(new MockResponse().setResponseCode(500));
        server.enqueue(new MockResponse().setResponseCode(200));

        runner.run(monitor.getId());
        assertThat(reload().getStatus()).isEqualTo(MonitorStatus.UP);

        runner.run(monitor.getId()); // 1st failure: below threshold
        assertThat(reload().getStatus()).isEqualTo(MonitorStatus.UP);
        assertThat(reload().getConsecutiveFailures()).isEqualTo(1);
        verify(alertService, never()).send(any());

        runner.run(monitor.getId()); // 2nd failure: DOWN + incident + alert
        assertThat(reload().getStatus()).isEqualTo(MonitorStatus.DOWN);
        Incident open = incidents.findByMonitorIdAndResolvedAtIsNull(monitor.getId()).orElseThrow();
        assertThat(open.getCause()).isEqualTo("Unexpected status 500");

        runner.run(monitor.getId()); // still down: same incident, more failed checks
        assertThat(incidents.findByMonitorIdAndResolvedAtIsNull(monitor.getId()).orElseThrow().getFailedChecks())
                .isEqualTo(3);

        runner.run(monitor.getId()); // recovered
        Monitor recovered = reload();
        assertThat(recovered.getStatus()).isEqualTo(MonitorStatus.UP);
        assertThat(recovered.getConsecutiveFailures()).isZero();
        List<Incident> all = incidents.findByMonitorIdOrderByStartedAtDesc(monitor.getId(), PageRequest.of(0, 10));
        assertThat(all).hasSize(1);
        assertThat(all.get(0).getResolvedAt()).isNotNull();

        ArgumentCaptor<AlertEvent> alerts = ArgumentCaptor.forClass(AlertEvent.class);
        verify(alertService, times(2)).send(alerts.capture());
        assertThat(alerts.getAllValues()).extracting(AlertEvent::type)
                .containsExactly(AlertEvent.Type.DOWN, AlertEvent.Type.RECOVERED);
        assertThat(results.findByMonitorIdOrderByCheckedAtDesc(monitor.getId(), PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(5);
    }

    @Test
    void pausedMonitorRecordsResultButDoesNotChangeState() {
        Monitor m = reload();
        m.setEnabled(false);
        m.setStatus(MonitorStatus.PAUSED);
        monitors.save(m);
        server.enqueue(new MockResponse().setResponseCode(500));
        server.enqueue(new MockResponse().setResponseCode(500));

        runner.run(monitor.getId());
        runner.run(monitor.getId());

        assertThat(reload().getStatus()).isEqualTo(MonitorStatus.PAUSED);
        verify(alertService, never()).send(any());
    }

    @Test
    void dispatcherClaimsDueMonitorsOnlyOnce() {
        Monitor m = reload();
        m.setNextCheckAt(Instant.now().minusSeconds(5));
        monitors.save(m);

        List<Long> first = jdbc.queryForList(CheckDispatcher.CLAIM_DUE_SQL, Long.class, 1000);
        List<Long> second = jdbc.queryForList(CheckDispatcher.CLAIM_DUE_SQL, Long.class, 1000);

        assertThat(first).contains(monitor.getId());
        assertThat(second).doesNotContain(monitor.getId());
        assertThat(reload().getNextCheckAt()).isAfter(Instant.now().plusSeconds(50));
    }

    private Monitor reload() {
        return monitors.findById(monitor.getId()).orElseThrow();
    }
}
