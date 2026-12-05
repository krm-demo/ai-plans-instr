package org.krmdemo.plansinstr.exec;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.core.model.events.CheckOneAuditEvent;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.util.Objects;

/**
 * Check one: the initial verification of the plan. A check retriever: it fetches nothing; when the {@link BusinessCheck} fails, the saga grounds out.
 */
public final class CheckOneRetriever implements Retriever<CheckOneAuditEvent> {

    private final BusinessCheck check;
    private final Clock clock;

    public CheckOneRetriever(BusinessCheck check, Clock clock) {
        this.check = Objects.requireNonNull(check, "check");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Only in {@code SCHEDULED}. */
    @Override
    public boolean appliesTo(PlanExecution input) {
        return input.auditStatus() == AuditStatus.SCHEDULED;
    }

    @Override
    public Mono<CheckOneAuditEvent> retrieve(PlanExecution input) {
        return check.validate(input).then(Mono.fromCallable(() -> CheckOneAuditEvent.passed(clock.instant())));
    }

    @Override
    public CheckOneAuditEvent failed(PlanExecution input, Throwable cause) {
        return CheckOneAuditEvent.failed(clock.instant(), cause);
    }
}
