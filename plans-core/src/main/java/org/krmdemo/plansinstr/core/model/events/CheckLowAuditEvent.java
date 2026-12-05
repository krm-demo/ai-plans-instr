package org.krmdemo.plansinstr.core.model.events;

import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import lombok.Builder;
import lombok.With;
import com.fasterxml.jackson.annotation.JsonTypeName;

import java.time.Instant;
import java.util.Objects;

/**
 * Check low, in the Swept-In branch ({@code LOW_BALANCE}): can the missing money come back from the investment
 * account?
 *
 * <p>Statuses: {@code CHECK_LOW_PASSED}, {@code CHECK_LOW_FAILED}, {@code CHECK_LOW_TIMEOUT}. Produced by {@code CheckLowRetriever}.
 */
@JsonTypeName("CHECK_LOW")
@Builder(toBuilder = true)
public record CheckLowAuditEvent(@With Timeline timeline, AuditStatus status, String error) implements CheckAuditEvent {

    public CheckLowAuditEvent {
        Objects.requireNonNull(timeline, "timeline");
        Objects.requireNonNull(status, "status");
        if (status != AuditStatus.CHECK_LOW_PASSED && status != AuditStatus.CHECK_LOW_FAILED && status != AuditStatus.CHECK_LOW_TIMEOUT) {
            throw new IllegalArgumentException("not a status of CheckLow: " + status);
        }
    }

    public static CheckLowAuditEvent passed(Instant at) {
        return new CheckLowAuditEvent(Timeline.at(at), AuditStatus.CHECK_LOW_PASSED, null);
    }

    /** {@code CHECK_LOW_TIMEOUT} for a timeout, {@code CHECK_LOW_FAILED} for anything else (a rejection included). */
    public static CheckLowAuditEvent failed(Instant at, Throwable cause) {
        return new CheckLowAuditEvent(Timeline.at(at),
                Failures.isTimeout(cause) ? AuditStatus.CHECK_LOW_TIMEOUT : AuditStatus.CHECK_LOW_FAILED, String.valueOf(cause));
    }
}
