package org.krmdemo.plansinstr.core.model;

import org.krmdemo.plansinstr.core.model.enums.PlanStatus;
import org.krmdemo.plansinstr.core.model.enums.PlanType;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.With;

import java.time.LocalDateTime;
import java.util.Currency;
import java.util.UUID;

/**
 * Persistent plan instructions: what a user asked the bank to do with their two accounts, and how often. Created,
 * changed, paused and cancelled through the REST API ({@code plans-lambda}); every {@link PlanExecution} embeds a
 * copy of them as they were when it was scheduled. The domain:
 * <a href="https://github.com/krm-demo/ai-plans-instr/blob/main/plans-core/docs/domain.md">plans-core/docs/domain.md</a>
 * §4; every property:
 * <a href="https://github.com/krm-demo/ai-plans-instr/blob/main/plans-core/docs/model-spec.md">plans-core/docs/model-spec.md</a>.
 *
 * <p>Build one with {@link #builder()}, change one with {@link #toBuilder()} (or {@code withRestInfo}); JSON uses
 * the canonical constructor, so the validation below applies to both.
 *
 * <p>Create vs. update is decided by {@code version}: a {@code null} version means the
 * record is new and will be inserted (its {@code planId} must be {@code null} and is
 * generated); a non-null version means an update that only succeeds if it equals the stored
 * version (optimistic locking).
 *
 * <p>The whole record is stored in the {@code payload} JSONB column; {@code planId},
 * {@code createdAt}, {@code updatedAt} and {@code version} are also real columns, and the
 * column values are authoritative when a record is read back.
 *
 * @param planId      primary key, a time-ordered UUIDv7 generated on create (must be
 *                    {@code null} on create)
 * @param planType    kind of plan
 * @param planStatus  lifecycle state (active, paused, cancelled)
 * @param userId      owner of the plan
 * @param ddaAccInfo  funding account details
 * @param invAccInfo  investment account details
 * @param currency    ISO 4217 currency of the plan
 * @param thresholdInfo threshold and nominal limits; optional
 * @param planFrequency how often the plan runs: the {@link TimeSlot} of the next execution when one completes;
 *                    {@link PlanFrequency#ONE_TIME} runs once. Optional: {@code null} (a client that does not
 *                    send it, or a plan saved before 5 Dec 2026) means one-time; see {@link #frequency()}
 * @param restInfo    who saved it, when, and on which build; set by the server on every save
 * @param createdAt   set by the repository on create (UTC); ignored on input
 * @param updatedAt   set by the repository on every save (UTC); ignored on input
 * @param version     starts at 0 and is incremented by every successful update
 */
@Builder(toBuilder = true)
public record PlanInstructions(
        UUID planId,
        @NotNull PlanType planType,
        @NotNull PlanStatus planStatus,
        @NotBlank String userId,
        @NotNull @Valid DdaAccInfo ddaAccInfo,
        @NotNull @Valid InvAccInfo invAccInfo,
        @NotNull Currency currency,
        @Valid ThresholdsInfo thresholdInfo,
        PlanFrequency planFrequency,
        @With @Valid RestInfo restInfo,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Long version) {

    /** {@link #planFrequency()}, or {@link PlanFrequency#ONE_TIME} when it is not set. Calculated, not stored. */
    @JsonIgnore
    public PlanFrequency frequency() {
        return planFrequency == null ? PlanFrequency.ONE_TIME : planFrequency;
    }
}
