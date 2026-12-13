package com.healthmonitor.check;

import com.healthmonitor.monitor.MonitorStatus;

/** What a single check result does to a monitor's state. Pure logic, easy to unit test. */
public enum StatusTransition {
    /** Healthy and still healthy, or failing but below the threshold. */
    NONE,
    /** Enough consecutive failures: open an incident and alert. */
    WENT_DOWN,
    /** Already down and still failing: extend the open incident. */
    STILL_DOWN,
    /** Was down and this check succeeded: resolve the incident and alert. */
    RECOVERED;

    public static StatusTransition evaluate(MonitorStatus current, boolean success,
                                            int consecutiveFailuresAfter, int threshold) {
        if (success) {
            return current == MonitorStatus.DOWN ? RECOVERED : NONE;
        }
        if (current == MonitorStatus.DOWN) {
            return STILL_DOWN;
        }
        return consecutiveFailuresAfter >= threshold ? WENT_DOWN : NONE;
    }
}
