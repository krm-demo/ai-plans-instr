package org.krmdemo.plansinstr.core.model.events;

import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import lombok.Builder;
import lombok.With;
import com.fasterxml.jackson.annotation.JsonTypeName;

import java.time.Instant;
import java.util.Objects;

/**
 * Check high, in the Swept-Out branch ({@code HIGH_BALANCE}): can the excess go to the investment account?
 *
 * <p>Statuses: {@code CHECK_HIGH_PASSED}, {@code CHECK_HIGH_FAILED}, {@code CHECK_HIGH_TIMEOUT}. Produced by {@code CheckHighRetriever}.
 */
@JsonTypeName("CHECK_HIGH")
@Builder(toBuilder = true)
public record CheckHighAuditEvent(@With Timeline timeline, AuditStatus status, String error) implements CheckAuditEvent {

    public CheckHighAuditEvent {
        Objects.requireNonNull(timeline, "timeline");
        Objects.requireNonNull(status, "status");
        if (status != AuditStatus.CHECK_HIGH_PASSED && status != AuditStatus.CHECK_HIGH_FAILED && status != AuditStatus.CHECK_HIGH_TIMEOUT) {
            throw new IllegalArgumentException("not a status of CheckHigh: " + status);
        }
    }

    public static CheckHighAuditEvent passed(Instant at) {
        return new CheckHighAuditEvent(Timeline.at(at), AuditStatus.CHECK_HIGH_PASSED, null);
    }

    /** {@code CHECK_HIGH_TIMEOUT} for a timeout, {@code CHECK_HIGH_FAILED} for anything else (a rejection included). */
    public static CheckHighAuditEvent failed(Instant at, Throwable cause) {
        return new CheckHighAuditEvent(Timeline.at(at),
                Failures.isTimeout(cause) ? AuditStatus.CHECK_HIGH_TIMEOUT : AuditStatus.CHECK_HIGH_FAILED, String.valueOf(cause));
    }
}
