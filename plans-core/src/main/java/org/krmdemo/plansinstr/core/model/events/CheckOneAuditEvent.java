package org.krmdemo.plansinstr.core.model.events;

import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import lombok.Builder;
import lombok.With;
import com.fasterxml.jackson.annotation.JsonTypeName;

import java.time.Instant;
import java.util.Objects;

/**
 * Check one: the initial verification of the plan, before anything is fetched.
 *
 * <p>Statuses: {@code CHECK_ONE_PASSED}, {@code CHECK_ONE_FAILED}, {@code CHECK_ONE_TIMEOUT}. Produced by {@code CheckOneRetriever}.
 */
@JsonTypeName("CHECK_ONE")
@Builder(toBuilder = true)
public record CheckOneAuditEvent(@With Timeline timeline, AuditStatus status, String error) implements CheckAuditEvent {

    public CheckOneAuditEvent {
        Objects.requireNonNull(timeline, "timeline");
        Objects.requireNonNull(status, "status");
        if (status != AuditStatus.CHECK_ONE_PASSED && status != AuditStatus.CHECK_ONE_FAILED && status != AuditStatus.CHECK_ONE_TIMEOUT) {
            throw new IllegalArgumentException("not a status of CheckOne: " + status);
        }
    }

    public static CheckOneAuditEvent passed(Instant at) {
        return new CheckOneAuditEvent(Timeline.at(at), AuditStatus.CHECK_ONE_PASSED, null);
    }

    /** {@code CHECK_ONE_TIMEOUT} for a timeout, {@code CHECK_ONE_FAILED} for anything else (a rejection included). */
    public static CheckOneAuditEvent failed(Instant at, Throwable cause) {
        return new CheckOneAuditEvent(Timeline.at(at),
                Failures.isTimeout(cause) ? AuditStatus.CHECK_ONE_TIMEOUT : AuditStatus.CHECK_ONE_FAILED, String.valueOf(cause));
    }
}
