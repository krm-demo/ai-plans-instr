package org.krmdemo.plansinstr.dashboard.model;

import org.krmdemo.plansinstr.core.model.enums.AuditStatus;

import java.time.Instant;

/**
 * The three groups the dashboard shows executions in. Derived, never stored: a final
 * {@link AuditStatus} means executed; otherwise a start time means a worker has claimed it.
 */
public enum ExecutionPhase {

    /** Scheduled and not claimed yet. */
    TO_BE_EXECUTED,
    /** Claimed by a worker; the saga is running. */
    BEING_EXECUTED,
    /** Ended in a success or a grounded failure. */
    EXECUTED;

    /** The phase of an execution with this status, started at {@code startedAt} (or {@code null}). */
    public static ExecutionPhase of(AuditStatus status, Instant startedAt) {
        if (status.isFinal()) {
            return EXECUTED;
        }
        return startedAt == null ? TO_BE_EXECUTED : BEING_EXECUTED;
    }

    /** Label for the page: "to be executed". */
    public String label() {
        return name().toLowerCase().replace('_', ' ');
    }
}
