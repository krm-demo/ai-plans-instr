package org.krmdemo.plansinstr.core.model;

import org.krmdemo.plansinstr.core.model.enums.PlanType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import lombok.Builder;
import java.util.List;
import java.util.UUID;

/** Input and output DTOs of the Lambda functions that are not {@link PlanInstructions} itself. */
public final class PlanApi {

    private PlanApi() {
    }

    /** Input of {@code loadPlan}. */
    @Builder(toBuilder = true)
    public record LoadRequest(@NotNull UUID planId) {
    }

    /** Input of {@code lookupPlan}: the current (non-cancelled) plan of a user for a plan type. */
    @Builder(toBuilder = true)
    public record LookupRequest(
            @NotBlank String userId,
            @NotNull PlanType planType) {
    }

    /** Output of {@code searchPlans}. {@code limit} and {@code offset} echo the applied paging. */
    @Builder(toBuilder = true)
    public record SearchResult(
            List<PlanInstructions> items,
            int limit,
            int offset) {
    }
}
