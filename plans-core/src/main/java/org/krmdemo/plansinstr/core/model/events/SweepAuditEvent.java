package org.krmdemo.plansinstr.core.model.events;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import lombok.With;
import com.fasterxml.jackson.annotation.JsonTypeName;

import java.time.Instant;
import java.util.Objects;

/**
 * The money move that ends the saga: {@code CHECK_LOW_PASSED → SWEPT_IN}, {@code CHECK_HIGH_PASSED → SWEPT_OUT}. A
 * failed move grounds out in its branch's failure pair ({@code CHECK_LOW_*} or {@code CHECK_HIGH_*}). Produced by
 * {@code SweepRetriever}.
 */
@JsonTypeName("SWEEP")
public record SweepAuditEvent(@With Timeline timeline, AuditStatus status, String error) implements AuditEvent {

    public SweepAuditEvent {
        Objects.requireNonNull(timeline, "timeline");
        Objects.requireNonNull(status, "status");
    }

    /**
     * @throws IllegalStateException when {@code from} is not {@code CHECK_LOW_PASSED} or {@code CHECK_HIGH_PASSED}
     */
    public static SweepAuditEvent swept(Instant at, AuditStatus from) {
        return new SweepAuditEvent(Timeline.at(at), from.swept(), null);
    }

    public static SweepAuditEvent failed(Instant at, AuditStatus from, Throwable cause) {
        return new SweepAuditEvent(Timeline.at(at), from.failure(Failures.isTimeout(cause)), String.valueOf(cause));
    }

    @Override
    public PlanExecution derive(PlanExecution input) {
        return input;
    }
}
