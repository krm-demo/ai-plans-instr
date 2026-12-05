package org.krmdemo.plansinstr.core.model.events;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.ThresholdsInfo;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import lombok.Builder;
import lombok.With;
import com.fasterxml.jackson.annotation.JsonTypeName;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * The DDA's current balance <i>x</i>, and the split it decides: {@code LOW_BALANCE} when <i>x</i> &lt; <i>T</i>,
 * {@code HIGH_BALANCE} when <i>x</i> ≥ <i>T</i> ({@code T = thresholdMax} of the execution's plan, for now). Derives
 * {@code balance}. Produced by {@code BalanceRetriever}, right after check one.
 *
 * <p>When the balance cannot be fetched, or the plan has no threshold to split on, the event carries the failure of
 * check one ({@code CHECK_ONE_FAILED} / {@code CHECK_ONE_TIMEOUT}).
 *
 * @param balance the balance fetched; {@code null} when the fetch failed
 */
@JsonTypeName("BALANCE")
@Builder(toBuilder = true)
public record BalanceAuditEvent(@With Timeline timeline, AuditStatus status, BigDecimal balance, String error)
        implements DataAuditEvent {

    public BalanceAuditEvent {
        Objects.requireNonNull(timeline, "timeline");
        Objects.requireNonNull(status, "status");
        if (status.carriesData()) {
            Objects.requireNonNull(balance, "balance");
        }
    }

    /** The balance fetched for {@code input} (in {@code CHECK_ONE_PASSED}), split on the plan's threshold. */
    public static BalanceAuditEvent fetched(Instant at, PlanExecution input, BigDecimal balance) {
        ThresholdsInfo thresholds = input.planInstr().thresholdInfo();
        BigDecimal threshold = thresholds == null ? null : thresholds.thresholdMax();
        if (threshold == null) {
            return new BalanceAuditEvent(Timeline.at(at), input.auditStatus().failure(false), balance,
                    "no threshold: cannot tell a low balance from a high one");
        }
        return new BalanceAuditEvent(Timeline.at(at), AuditStatus.balance(balance.subtract(threshold)), balance, null);
    }

    /** The failure of the checkpoint {@code from} belongs to (check one, after {@code CHECK_ONE_PASSED}). */
    public static BalanceAuditEvent failed(Instant at, AuditStatus from, Throwable cause) {
        return new BalanceAuditEvent(Timeline.at(at), from.failure(Failures.isTimeout(cause)), null,
                String.valueOf(cause));
    }

    @Override
    public PlanExecution derive(PlanExecution input) {
        return input.withBalance(balance);
    }
}
