package org.krmdemo.plansinstr.core.model.events;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.ThresholdsInfo;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.core.model.enums.MoneyMoveStage;
import lombok.Builder;
import lombok.With;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonTypeName;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * The end of the cash sweep: the swept amount, calculated (no exchange with an outside service), and the money-move
 * status that tells which stages the execution is forwarded to ({@link MoneyMoveStage#after}):
 * <ul>
 *   <li>{@code CHECK_LOW_PASSED → SWEPT_IN}: {@code sweptAmt = min(T − balance, sweptInMax)};</li>
 *   <li>{@code CHECK_HIGH_PASSED → SWEPT_OUT}: {@code sweptAmt = balance − T}, at most {@code sweptOutMax}.</li>
 * </ul>
 * <i>T</i> is the threshold the split used ({@code thresholdMax}), so this is Cash-Sweep-Math (plans-math) with one
 * threshold and no nominals, until the split follows all four thresholds.
 *
 * <p>When nothing can come back ({@code sweptInMax} = 0: Swept In Zero) or the excess is more than the investment
 * account can take (Swept Out Overflow), the event carries the branch's failure ({@code CHECK_LOW_FAILED} /
 * {@code CHECK_HIGH_FAILED}) and no amount. Produced by {@code SweptAmountRetriever}.
 *
 * @param sweptAmt what the money move has to move; {@code null} on a failure
 */
@JsonTypeName("SWEPT_AMOUNT")
@Builder(toBuilder = true)
public record SweptAmountAuditEvent(@With Timeline timeline, AuditStatus status, BigDecimal sweptAmt, String error)
        implements AuditEvent {

    public SweptAmountAuditEvent {
        Objects.requireNonNull(timeline, "timeline");
        Objects.requireNonNull(status, "status");
        if (status.carriesData()) {
            Objects.requireNonNull(sweptAmt, "sweptAmt");
        }
    }

    /**
     * Calculates the swept amount of {@code input} (in {@code CHECK_LOW_PASSED} or {@code CHECK_HIGH_PASSED}) from its
     * balance, its plan's threshold and its positions.
     *
     * @throws IllegalStateException in any other status
     */
    public static SweptAmountAuditEvent calculated(Instant at, PlanExecution input) {
        AuditStatus from = input.auditStatus();
        AuditStatus swept = from.swept();
        ThresholdsInfo thresholds = input.planInstr().thresholdInfo();
        BigDecimal threshold = thresholds == null ? null : thresholds.thresholdMax();
        BigDecimal balance = input.balance();
        if (threshold == null || balance == null) {
            return failed(at, from, "no balance or no threshold");
        }
        if (swept == AuditStatus.SWEPT_IN) {
            BigDecimal sweptInMax = input.sweptInMax();
            if (sweptInMax == null || sweptInMax.signum() <= 0) {
                return failed(at, from, "Swept In Zero: nothing can come back (sweptInMax " + sweptInMax + ")");
            }
            return new SweptAmountAuditEvent(Timeline.at(at), swept, threshold.subtract(balance).min(sweptInMax), null);
        }
        BigDecimal excess = balance.subtract(threshold);
        BigDecimal sweptOutMax = input.sweptOutMax();
        if (sweptOutMax == null || excess.compareTo(sweptOutMax) > 0) {
            return failed(at, from, "Swept Out Overflow: " + excess + " is more than sweptOutMax " + sweptOutMax);
        }
        return new SweptAmountAuditEvent(Timeline.at(at), swept, excess, null);
    }

    /** The failure of the branch {@code from} belongs to. */
    public static SweptAmountAuditEvent failed(Instant at, AuditStatus from, Throwable cause) {
        return new SweptAmountAuditEvent(Timeline.at(at), from.failure(Failures.isTimeout(cause)), null,
                String.valueOf(cause));
    }

    private static SweptAmountAuditEvent failed(Instant at, AuditStatus from, String error) {
        return new SweptAmountAuditEvent(Timeline.at(at), from.failure(false), null, error);
    }

    /** The stages the execution goes on to; empty on a failure. Calculated. */
    @JsonIgnore
    public List<MoneyMoveStage> forwardedTo() {
        return MoneyMoveStage.after(status);
    }

    @Override
    public PlanExecution derive(PlanExecution input) {
        return input.withSweptAmt(sweptAmt);
    }
}
