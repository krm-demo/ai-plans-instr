package org.krmdemo.plansinstr.exec;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.core.model.events.CheckLowAuditEvent;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.util.Objects;

/**
 * Check low, in the Swept-In branch: can the missing money come back? A check retriever: it fetches nothing; when the {@link BusinessCheck} fails, the saga grounds out.
 */
public final class CheckLowRetriever implements Retriever<CheckLowAuditEvent> {

    private final BusinessCheck check;
    private final Clock clock;

    public CheckLowRetriever(BusinessCheck check, Clock clock) {
        this.check = Objects.requireNonNull(check, "check");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Only in {@code LOW_BALANCE}. */
    @Override
    public boolean appliesTo(PlanExecution input) {
        return input.auditStatus() == AuditStatus.LOW_BALANCE;
    }

    @Override
    public Mono<CheckLowAuditEvent> retrieve(PlanExecution input) {
        return check.validate(input).then(Mono.fromCallable(() -> CheckLowAuditEvent.passed(clock.instant())));
    }

    @Override
    public CheckLowAuditEvent failed(PlanExecution input, Throwable cause) {
        return CheckLowAuditEvent.failed(clock.instant(), cause);
    }
}
