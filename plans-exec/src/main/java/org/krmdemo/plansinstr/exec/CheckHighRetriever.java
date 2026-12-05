package org.krmdemo.plansinstr.exec;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.core.model.events.CheckHighAuditEvent;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.util.Objects;

/**
 * Check high, in the Swept-Out branch: can the excess go out? A check retriever: it fetches nothing; when the {@link BusinessCheck} fails, the saga grounds out.
 */
public final class CheckHighRetriever implements Retriever<CheckHighAuditEvent> {

    private final BusinessCheck check;
    private final Clock clock;

    public CheckHighRetriever(BusinessCheck check, Clock clock) {
        this.check = Objects.requireNonNull(check, "check");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Only in {@code HIGH_BALANCE}. */
    @Override
    public boolean appliesTo(PlanExecution input) {
        return input.auditStatus() == AuditStatus.HIGH_BALANCE;
    }

    @Override
    public Mono<CheckHighAuditEvent> retrieve(PlanExecution input) {
        return check.validate(input).then(Mono.fromCallable(() -> CheckHighAuditEvent.passed(clock.instant())));
    }

    @Override
    public CheckHighAuditEvent failed(PlanExecution input, Throwable cause) {
        return CheckHighAuditEvent.failed(clock.instant(), cause);
    }
}
