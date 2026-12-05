package org.krmdemo.plansinstr.exec;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.core.model.events.BalanceAuditEvent;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Objects;
import java.util.function.Function;

/**
 * A data retriever: fetches the DDA's current balance, right after check one; its event splits the saga into the
 * Swept-In ({@code LOW_BALANCE}) and the Swept-Out ({@code HIGH_BALANCE}) branch.
 */
public final class BalanceRetriever implements Retriever<BalanceAuditEvent> {

    private final Function<PlanExecution, Mono<BigDecimal>> currentBalance;
    private final Clock clock;

    /**
     * @param currentBalance the DDA's current balance, typically one call to a REST API
     */
    public BalanceRetriever(Function<PlanExecution, Mono<BigDecimal>> currentBalance, Clock clock) {
        this.currentBalance = Objects.requireNonNull(currentBalance, "currentBalance");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Only in {@code CHECK_ONE_PASSED}. */
    @Override
    public boolean appliesTo(PlanExecution input) {
        return input.auditStatus() == AuditStatus.CHECK_ONE_PASSED;
    }

    @Override
    public Mono<BalanceAuditEvent> retrieve(PlanExecution input) {
        return currentBalance.apply(input).map(balance -> BalanceAuditEvent.fetched(clock.instant(), input, balance));
    }

    @Override
    public BalanceAuditEvent failed(PlanExecution input, Throwable cause) {
        return BalanceAuditEvent.failed(clock.instant(), input.auditStatus(), cause);
    }
}
