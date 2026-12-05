package org.krmdemo.plansinstr.core.model.events;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import lombok.Builder;
import lombok.With;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonTypeName;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * The investment account's current market value, and the two limits of plans-math that follow from it:
 * <ul>
 *   <li>{@code sweptInMax} (<i>A</i>) = {@code marketValue}: more cannot come back;</li>
 *   <li>{@code sweptOutMax} (<i>L</i>) = {@code moneyMoveMax − marketValue}: the room left under the total.</li>
 * </ul>
 * Only {@code marketValue} and {@code moneyMoveMax} (the total in force at the moment of the fetch) are stored; the
 * two limits are calculated, and derived into the execution. Produced by {@code PositionsRetriever}, after the split.
 *
 * <p>A data retriever decides nothing: a fetched event keeps the status it found ({@code LOW_BALANCE} or
 * {@code HIGH_BALANCE}). A failed fetch carries the failure of that branch's checkpoint ({@code CHECK_LOW_*} or
 * {@code CHECK_HIGH_*}).
 *
 * @param marketValue  the investment account's market value; {@code null} when the fetch failed
 * @param moneyMoveMax the total ({@code TOTAL_MONEY_MOVE_MAX}) the limit {@code sweptOutMax} is taken from
 */
@JsonTypeName("POSITIONS")
@Builder(toBuilder = true)
public record PositionsAuditEvent(@With Timeline timeline, AuditStatus status, BigDecimal marketValue,
                                  BigDecimal moneyMoveMax, String error) implements DataAuditEvent {

    public PositionsAuditEvent {
        Objects.requireNonNull(timeline, "timeline");
        Objects.requireNonNull(status, "status");
        if (status.carriesData()) {
            Objects.requireNonNull(marketValue, "marketValue");
            Objects.requireNonNull(moneyMoveMax, "moneyMoveMax");
        }
    }

    /** The positions fetched in the status {@code from}, which they keep. */
    public static PositionsAuditEvent fetched(Instant at, AuditStatus from, BigDecimal marketValue,
                                              BigDecimal moneyMoveMax) {
        return new PositionsAuditEvent(Timeline.at(at), from, marketValue, moneyMoveMax, null);
    }

    /** The failure of the checkpoint {@code from} belongs to. */
    public static PositionsAuditEvent failed(Instant at, AuditStatus from, Throwable cause) {
        return new PositionsAuditEvent(Timeline.at(at), from.failure(Failures.isTimeout(cause)), null, null,
                String.valueOf(cause));
    }

    /** <i>A</i>: {@code marketValue}; calculated. */
    @JsonIgnore
    public BigDecimal sweptInMax() {
        return marketValue;
    }

    /** <i>L</i>: {@code moneyMoveMax − marketValue}; calculated. */
    @JsonIgnore
    public BigDecimal sweptOutMax() {
        return marketValue == null || moneyMoveMax == null ? null : moneyMoveMax.subtract(marketValue);
    }

    @Override
    public PlanExecution derive(PlanExecution input) {
        return input.withPositions(sweptInMax(), sweptOutMax());
    }
}
