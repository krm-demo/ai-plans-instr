package org.krmdemo.plansinstr.exec;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.core.model.events.SweepAuditEvent;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.util.Objects;
import java.util.function.Function;

/** Moves the money, at the end of either branch: {@code SWEPT_IN} or {@code SWEPT_OUT}. */
public final class SweepRetriever implements Retriever<SweepAuditEvent> {

    private final Function<PlanExecution, Mono<Void>> moveMoney;
    private final Clock clock;

    /**
     * @param moveMoney the money move, typically one call to a REST API
     */
    public SweepRetriever(Function<PlanExecution, Mono<Void>> moveMoney, Clock clock) {
        this.moveMoney = Objects.requireNonNull(moveMoney, "moveMoney");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Only in {@code CHECK_LOW_PASSED} or {@code CHECK_HIGH_PASSED}. */
    @Override
    public boolean appliesTo(PlanExecution input) {
        return input.auditStatus() == AuditStatus.CHECK_LOW_PASSED
                || input.auditStatus() == AuditStatus.CHECK_HIGH_PASSED;
    }

    @Override
    public Mono<SweepAuditEvent> retrieve(PlanExecution input) {
        return moveMoney.apply(input).then(Mono.fromCallable(() -> SweepAuditEvent.swept(clock.instant(),
                input.auditStatus())));
    }

    @Override
    public SweepAuditEvent failed(PlanExecution input, Throwable cause) {
        return SweepAuditEvent.failed(clock.instant(), input.auditStatus(), cause);
    }
}
