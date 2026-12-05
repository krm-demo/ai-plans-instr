package org.krmdemo.plansinstr.exec;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.core.model.events.PositionsAuditEvent;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Objects;
import java.util.function.Function;

/**
 * A data retriever: fetches the investment account's current market value, after the split. Its event gives
 * {@code sweptInMax} (the market value) and {@code sweptOutMax} ({@code moneyMoveMax} minus the market value).
 */
public final class PositionsRetriever implements Retriever<PositionsAuditEvent> {

    private final Function<PlanExecution, Mono<BigDecimal>> marketValue;
    private final BigDecimal moneyMoveMax;
    private final Clock clock;

    /**
     * @param marketValue  the investment account's market value, typically one call to a REST API
     * @param moneyMoveMax {@code TOTAL_MONEY_MOVE_MAX}: a constant for now
     */
    public PositionsRetriever(Function<PlanExecution, Mono<BigDecimal>> marketValue, BigDecimal moneyMoveMax,
                              Clock clock) {
        this.marketValue = Objects.requireNonNull(marketValue, "marketValue");
        this.moneyMoveMax = Objects.requireNonNull(moneyMoveMax, "moneyMoveMax");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Only in {@code LOW_BALANCE} or {@code HIGH_BALANCE}. */
    @Override
    public boolean appliesTo(PlanExecution input) {
        return input.auditStatus() == AuditStatus.LOW_BALANCE || input.auditStatus() == AuditStatus.HIGH_BALANCE;
    }

    @Override
    public Mono<PositionsAuditEvent> retrieve(PlanExecution input) {
        return marketValue.apply(input).map(value ->
                PositionsAuditEvent.fetched(clock.instant(), input.auditStatus(), value, moneyMoveMax));
    }

    @Override
    public PositionsAuditEvent failed(PlanExecution input, Throwable cause) {
        return PositionsAuditEvent.failed(clock.instant(), input.auditStatus(), cause);
    }
}
