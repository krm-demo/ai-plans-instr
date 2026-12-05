package org.krmdemo.plansinstr.core.model;

import jakarta.validation.constraints.NotBlank;
import lombok.Builder;

/**
 * Demand deposit account (DDA) that funds the plan.
 *
 * @param ddaAccNum DDA account number
 * @param ddaBankId identifier of the bank that holds the DDA
 */
@Builder(toBuilder = true)
public record DdaAccInfo(
        @NotBlank String ddaAccNum,
        @NotBlank String ddaBankId) {
}
