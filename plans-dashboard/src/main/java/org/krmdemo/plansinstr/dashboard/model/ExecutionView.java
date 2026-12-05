package org.krmdemo.plansinstr.dashboard.model;

import org.krmdemo.plansinstr.core.model.PlanInstructions;
import org.krmdemo.plansinstr.core.model.ThresholdsInfo;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The full current state of one {@code PlanExecution}, as the dashboard receives it: every SSE
 * event carries one whole view, never a diff, so the last event received for an execution fixes
 * what is shown (idempotent; a late or repeated event is harmless).
 *
 * <p>This is also the first draft of what the real pipeline will emit. Fields that
 * {@code PlanExecution} does not have yet are invented by the mock for now: {@link #startedAt},
 * {@link #finishedAt}, {@link #retries} and {@link #delays}; so are the three amounts the
 * retrievers report ({@link Amounts}).
 *
 * @param executionId id of the execution ({@code PlanExecution.executionId})
 * @param plan        what the dashboard shows of the plan instructions
 * @param auditStatus current status of the saga
 * @param scheduledAt when the execution is due
 * @param startedAt   when a worker claimed it first; {@code null} while to be executed
 * @param finishedAt  when it reached a final status; {@code null} until then
 * @param retries     how many times a stage was tried again
 * @param amounts     what the retrievers reported so far, and the amount swept
 * @param delays      throttle and retry waits, in time order
 */
public record ExecutionView(
        UUID executionId,
        PlanRef plan,
        AuditStatus auditStatus,
        Instant scheduledAt,
        Instant startedAt,
        Instant finishedAt,
        int retries,
        Amounts amounts,
        List<Delay> delays) {

    public ExecutionView {
        Objects.requireNonNull(executionId, "executionId");
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(auditStatus, "auditStatus");
        Objects.requireNonNull(scheduledAt, "scheduledAt");
        amounts = amounts == null ? Amounts.NONE : amounts;
        delays = delays == null ? List.of() : List.copyOf(delays);
        if (retries < 0) {
            throw new IllegalArgumentException("retries < 0");
        }
        if (amounts.totalSwept() != null && !auditStatus.isSuccess()) {
            throw new IllegalArgumentException("totalSwept is only for a final money move, not " + auditStatus);
        }
        if (auditStatus.isFinal() != (finishedAt != null)) {
            throw new IllegalArgumentException("finishedAt must be set exactly when the status is final: " + auditStatus);
        }
        if (finishedAt != null && startedAt == null) {
            throw new IllegalArgumentException("finished but never started");
        }
    }

    /** A new execution, to be executed at {@code scheduledAt}. */
    public static ExecutionView scheduled(UUID executionId, PlanRef plan, Instant scheduledAt) {
        return new ExecutionView(executionId, plan, AuditStatus.SCHEDULED, scheduledAt,
                null, null, 0, Amounts.NONE, List.of());
    }

    /** Executed, being executed or to be executed. */
    @JsonProperty("phase")
    public ExecutionPhase phase() {
        return ExecutionPhase.of(auditStatus, startedAt);
    }

    /** From start to finish (or to {@code now} while running); {@code null} before the start. */
    public Duration durationAt(Instant now) {
        if (startedAt == null) {
            return null;
        }
        return Duration.between(startedAt, finishedAt != null ? finishedAt : now);
    }

    /** Claimed by a worker at {@code at}. */
    public ExecutionView started(Instant at) {
        return new ExecutionView(executionId, plan, auditStatus, scheduledAt, at, finishedAt, retries, amounts, delays);
    }

    /** A new status; {@code at} is the finish time when the status is final. */
    public ExecutionView withStatus(AuditStatus status, Instant at) {
        return new ExecutionView(executionId, plan, status, scheduledAt, startedAt,
                status.isFinal() ? at : null, retries, amounts, delays);
    }

    /** New amounts (with the status they belong to, since {@code totalSwept} needs a success). */
    public ExecutionView withAmounts(Amounts amounts) {
        return new ExecutionView(executionId, plan, auditStatus, scheduledAt, startedAt, finishedAt, retries, amounts, delays);
    }

    /** One more wait; a {@link Delay.Kind#RETRY} wait also counts one retry. */
    public ExecutionView plusDelay(Delay delay) {
        List<Delay> more = new ArrayList<>(delays);
        more.add(delay);
        int moreRetries = delay.kind() == Delay.Kind.RETRY ? retries + 1 : retries;
        return new ExecutionView(executionId, plan, auditStatus, scheduledAt, startedAt, finishedAt, moreRetries, amounts, more);
    }

    /**
     * What the dashboard shows of the plan instructions.
     *
     * @param planId       id of the plan
     * @param title        one line for the table and the time line
     * @param currency     currency of every amount
     * @param thresholdMin lower edge of the threshold band; may be {@code null}
     * @param thresholdMax upper edge of the threshold band (T); may be {@code null}
     */
    public record PlanRef(UUID planId, String title, Currency currency,
                          BigDecimal thresholdMin, BigDecimal thresholdMax) {

        public PlanRef {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(currency, "currency");
        }

        /** The first line of a two-line label: the title up to the accounts ("rebalancing · user-03"). */
        public String name() {
            int i = title.indexOf(" · DDA ");
            return i < 0 ? title : title.substring(0, i);
        }

        /** The second line of a two-line label: the accounts ("DDA …0003 → INV …0003"); empty if the title has none. */
        public String accounts() {
            int i = title.indexOf(" · DDA ");
            return i < 0 ? "" : title.substring(i + 3);
        }

        /** From the plan instructions an execution embeds. */
        public static PlanRef of(PlanInstructions plan) {
            ThresholdsInfo t = plan.thresholdInfo();
            String title = plan.planType().name().toLowerCase().replace('_', ' ')
                    + " · " + plan.userId()
                    + " · DDA " + last4(plan.ddaAccInfo().ddaAccNum())
                    + " → INV " + last4(plan.invAccInfo().invAccNum());
            return new PlanRef(plan.planId(), title, plan.currency(),
                    t == null ? null : t.thresholdMin(), t == null ? null : t.thresholdMax());
        }

        private static String last4(String accNum) {
            return accNum.length() <= 4 ? accNum : "…" + accNum.substring(accNum.length() - 4);
        }
    }

    /**
     * The values the retrievers report, and the money moved. Any of them may be {@code null}
     * (not known yet).
     *
     * @param currentBalance x, read by Check One
     * @param sweptInMax     A, read by Check Two on a low balance
     * @param sweptOutMax    L, read by Check Two on a high balance
     * @param totalSwept     the amount moved; only for {@code SWEPT_IN} and {@code SWEPT_OUT}
     */
    public record Amounts(BigDecimal currentBalance, BigDecimal sweptInMax, BigDecimal sweptOutMax,
                          BigDecimal totalSwept) {

        /** Nothing reported yet. */
        public static final Amounts NONE = new Amounts(null, null, null, null);
    }

    /**
     * A wait inside the execution.
     *
     * @param kind why it waited
     * @param from start of the wait
     * @param to   end of the wait (known when the wait starts)
     */
    public record Delay(Kind kind, Instant from, Instant to) {

        public Delay {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(to, "to");
            if (to.isBefore(from)) {
                throw new IllegalArgumentException("a delay ends before it starts");
            }
        }

        /** Why an execution waits. */
        public enum Kind {
            /** A rate limiter held the call back. */
            THROTTLE,
            /** A call failed and is tried again after a back-off. */
            RETRY
        }
    }
}
