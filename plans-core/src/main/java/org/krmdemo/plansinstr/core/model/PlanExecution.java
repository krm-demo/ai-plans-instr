package org.krmdemo.plansinstr.core.model;

import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.core.model.events.AuditEvent;
import org.krmdemo.plansinstr.core.model.events.UnknownAuditEvent;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Builder;
import lombok.With;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Persistent saga state of one run of a plan: an immutable snapshot that every audit event
 * turns into a new snapshot.
 *
 * <p>A saga stage reduces the events of its retrievers with
 * {@code planExecOut = auditEvent.applyTo(planExecOut)} (or {@link #applyAll}). Because each
 * step returns a new object, the input every retriever received is never changed under it.
 *
 * <p>Derived amounts are stored as Postgres {@code numeric(18,2)}: the constructor rounds them
 * to 2 decimals (half-even) and rejects values with more than 16 integer digits, so the record,
 * its JSON and the column always hold the same value.
 *
 * <p><b>When it runs.</b> An execution is scheduled into a {@link TimeSlot} (two hours of a day), and
 * {@code scheduledAt} is a concrete instant inside it: the slot's begin plus a random offset
 * ({@link #slotOffset()}), so the executions of many plans do not all start at one moment. When it completes, the
 * plan's {@link #planFrequency()} gives the slot of the next execution (none for a one-time plan).
 *
 * <p>Build one with {@link #schedule} (a new execution) or {@link #builder()}; the saga changes it only through
 * {@link #apply}. JSON uses the canonical constructor. The domain:
 * <a href="https://github.com/krm-demo/ai-plans-instr/blob/main/plans-core/docs/domain.md">plans-core/docs/domain.md</a>
 * §5–6; every property:
 * <a href="https://github.com/krm-demo/ai-plans-instr/blob/main/plans-core/docs/model-spec.md">plans-core/docs/model-spec.md</a>
 * §3.
 *
 * @param executionId    id of this run
 * @param planInstr      the plan instructions as they were when this run was scheduled, embedded
 *                       by value: the execution never joins or refers to the
 *                       {@code plan_instructions} table, so a later edit or deletion of the plan
 *                       cannot change or break it. The next run copies the plan instructions
 *                       current at that moment.
 * @param scheduledAt    when the run is due: an instant inside {@code timeSlot}, to the millisecond
 * @param timeSlot       the two-hour slot the run was scheduled into; {@code null} on input (rows written before
 *                       5 Dec 2026) means the slot of {@code scheduledAt} in {@link TimeSlot#DEFAULT_ZONE}
 * @param auditStatus    derived: last status, except that the first failure sticks
 * @param balance        derived: the DDA's balance <i>x</i>, from {@code BalanceAuditEvent}
 * @param sweptInMax     derived: <i>A</i>, what can come back from the investment account, from
 *                       {@code PositionsAuditEvent}
 * @param sweptOutMax    derived: <i>L</i>, what the investment account can still take, from
 *                       {@code PositionsAuditEvent}
 * @param sweptAmt       derived: what the money move moves, from {@code SweptAmountAuditEvent}
 * @param auditEvents    every event applied so far, in the order applied
 * @param version        optimistic-locking version of the stored row; {@code null} before insert
 */
@Builder(toBuilder = true)
public record PlanExecution(
        UUID executionId,
        PlanInstructions planInstr,
        Instant scheduledAt,
        TimeSlot timeSlot,
        AuditStatus auditStatus,
        @With BigDecimal balance,
        BigDecimal sweptInMax,
        BigDecimal sweptOutMax,
        @With BigDecimal sweptAmt,
        List<AuditEvent> auditEvents,
        @With Long version) {

    /** Scale of the {@code numeric(18,2)} columns. */
    public static final int AMOUNT_SCALE = 2;
    /** Precision of the {@code numeric(18,2)} columns. */
    public static final int AMOUNT_PRECISION = 18;

    public PlanExecution {
        Objects.requireNonNull(executionId, "executionId");
        Objects.requireNonNull(planInstr, "planInstr");
        Objects.requireNonNull(scheduledAt, "scheduledAt");
        Objects.requireNonNull(auditStatus, "auditStatus");
        timeSlot = timeSlot == null ? TimeSlot.of(scheduledAt, TimeSlot.DEFAULT_ZONE) : timeSlot;
        if (!timeSlot.contains(scheduledAt)) {
            throw new IllegalArgumentException("scheduledAt " + scheduledAt + " is not in " + timeSlot);
        }
        balance = numeric18x2("balance", balance);
        sweptInMax = numeric18x2("sweptInMax", sweptInMax);
        sweptOutMax = numeric18x2("sweptOutMax", sweptOutMax);
        sweptAmt = numeric18x2("sweptAmt", sweptAmt);
        auditEvents = auditEvents == null ? List.of() : List.copyOf(auditEvents);
    }

    /** A new, not yet stored execution of {@code planInstr}, due at {@code scheduledAt} inside {@code timeSlot}. */
    public static PlanExecution schedule(UUID executionId, PlanInstructions planInstr,
                                         TimeSlot timeSlot, Instant scheduledAt) {
        return new PlanExecution(executionId, planInstr, scheduledAt, timeSlot, AuditStatus.SCHEDULED,
                null, null, null, null, List.of(), null);
    }

    /** A new, not yet stored execution, in the slot of {@code scheduledAt} in {@link TimeSlot#DEFAULT_ZONE}. */
    public static PlanExecution schedule(UUID executionId, PlanInstructions planInstr, Instant scheduledAt) {
        return schedule(executionId, planInstr, TimeSlot.of(scheduledAt, TimeSlot.DEFAULT_ZONE), scheduledAt);
    }

    /** How often the plan runs: of the embedded plan instructions ({@code ONE_TIME} if not set). Calculated. */
    @JsonIgnore
    public PlanFrequency planFrequency() {
        return planInstr.frequency();
    }

    /** How far into its {@link #timeSlot()} the run is due: {@code scheduledAt − timeSlot.begin}. Calculated. */
    @JsonIgnore
    public Duration slotOffset() {
        return timeSlot.offsetOf(scheduledAt);
    }

    /**
     * Applies one event: the event computes the derived properties (only when its status
     * carries data), the status is {@linkplain AuditStatus#merge merged}, and the event is
     * appended. Of what {@link AuditEvent#derive} returns, only the derived properties are
     * kept. Returns a new execution; this one is unchanged.
     */
    public PlanExecution apply(AuditEvent event) {
        Objects.requireNonNull(event, "event");
        AuditStatus incoming = event.status();
        PlanExecution derived = incoming != null && incoming.carriesData() ? event.derive(this) : this;
        List<AuditEvent> events = new ArrayList<>(auditEvents.size() + 1);
        events.addAll(auditEvents);
        events.add(event);
        return new PlanExecution(executionId, planInstr, scheduledAt, timeSlot,
                AuditStatus.merge(auditStatus, incoming),
                derived.balance(), derived.sweptInMax(), derived.sweptOutMax(), derived.sweptAmt(),
                events, version);
    }

    /** Applies the events in the given order. */
    public PlanExecution applyAll(Iterable<? extends AuditEvent> events) {
        PlanExecution out = this;
        for (AuditEvent event : events) {
            out = event.applyTo(out);
        }
        return out;
    }

    /**
     * Recomputes status and derived properties from {@link #auditEvents()}, starting from a
     * freshly scheduled execution. Equal to {@code this} unless the stored state was changed
     * some other way, so it can check a row read from the database.
     */
    public PlanExecution replay() {
        return new PlanExecution(executionId, planInstr, scheduledAt, timeSlot, AuditStatus.SCHEDULED,
                null, null, null, null, List.of(), version).applyAll(auditEvents);
    }

    /**
     * Whether an event of a type this build does not know is present. A worker should not run
     * the next stage of such an execution: it would compute derived properties without that
     * event. Leave it for a worker that knows it (for example let its visibility timeout expire).
     */
    @JsonIgnore
    public boolean hasUnknownEvents() {
        return auditEvents.stream().anyMatch(UnknownAuditEvent.class::isInstance);
    }

    /** For {@link AuditEvent#derive}: a copy with {@code sweptInMax} and {@code sweptOutMax} replaced. */
    public PlanExecution withPositions(BigDecimal sweptInMax, BigDecimal sweptOutMax) {
        return new PlanExecution(executionId, planInstr, scheduledAt, timeSlot, auditStatus,
                balance, sweptInMax, sweptOutMax, sweptAmt, auditEvents, version);
    }

    private static BigDecimal numeric18x2(String name, BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal scaled = value.setScale(AMOUNT_SCALE, RoundingMode.HALF_EVEN);
        if (scaled.precision() > AMOUNT_PRECISION) {
            throw new IllegalArgumentException(
                    name + " does not fit numeric(" + AMOUNT_PRECISION + "," + AMOUNT_SCALE + "): " + value);
        }
        return scaled;
    }
}
