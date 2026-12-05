package org.krmdemo.plansinstr.core.model;

import jakarta.validation.constraints.NotBlank;
import lombok.Builder;

/**
 * Investment account that receives the plan's contributions.
 *
 * @param invAccNum investment account number
 * @param occdCode  OCCD code of the investment account
 */
@Builder(toBuilder = true)
public record InvAccInfo(
        @NotBlank String invAccNum,
        @NotBlank String occdCode) {
}
