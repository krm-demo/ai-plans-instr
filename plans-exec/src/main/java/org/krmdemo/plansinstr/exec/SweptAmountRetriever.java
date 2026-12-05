package org.krmdemo.plansinstr.exec;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.core.model.events.SweptAmountAuditEvent;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.util.Objects;

/**
 * The last step of the cash sweep: calculates {@code sweptAmt} (calls nothing) and ends in {@code SWEPT_IN} or
 * {@code SWEPT_OUT}, the money-move status that forwards the execution to the money-move stages (out of scope here).
 */
public final class SweptAmountRetriever implements Retriever<SweptAmountAuditEvent> {

    private final Clock clock;

    public SweptAmountRetriever(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Only in {@code CHECK_LOW_PASSED} or {@code CHECK_HIGH_PASSED}. */
    @Override
    public boolean appliesTo(PlanExecution input) {
        return input.auditStatus() == AuditStatus.CHECK_LOW_PASSED
                || input.auditStatus() == AuditStatus.CHECK_HIGH_PASSED;
    }

    @Override
    public Mono<SweptAmountAuditEvent> retrieve(PlanExecution input) {
        return Mono.fromCallable(() -> SweptAmountAuditEvent.calculated(clock.instant(), input));
    }

    @Override
    public SweptAmountAuditEvent failed(PlanExecution input, Throwable cause) {
        return SweptAmountAuditEvent.failed(clock.instant(), input.auditStatus(), cause);
    }
}
