package com.healthmonitor.check;

import static com.healthmonitor.monitor.MonitorStatus.DOWN;
import static com.healthmonitor.monitor.MonitorStatus.PENDING;
import static com.healthmonitor.monitor.MonitorStatus.UP;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StatusTransitionTest {

    @Test
    void singleFailureBelowThresholdDoesNotAlert() {
        assertThat(StatusTransition.evaluate(UP, false, 1, 2)).isEqualTo(StatusTransition.NONE);
    }

    @Test
    void reachingThresholdGoesDown() {
        assertThat(StatusTransition.evaluate(UP, false, 2, 2)).isEqualTo(StatusTransition.WENT_DOWN);
        assertThat(StatusTransition.evaluate(PENDING, false, 1, 1)).isEqualTo(StatusTransition.WENT_DOWN);
    }

    @Test
    void furtherFailuresWhileDownExtendTheIncident() {
        assertThat(StatusTransition.evaluate(DOWN, false, 7, 2)).isEqualTo(StatusTransition.STILL_DOWN);
    }

    @Test
    void successWhileDownRecovers() {
        assertThat(StatusTransition.evaluate(DOWN, true, 0, 2)).isEqualTo(StatusTransition.RECOVERED);
    }

    @Test
    void successWhileUpChangesNothing() {
        assertThat(StatusTransition.evaluate(UP, true, 0, 2)).isEqualTo(StatusTransition.NONE);
        assertThat(StatusTransition.evaluate(PENDING, true, 0, 2)).isEqualTo(StatusTransition.NONE);
    }
}
