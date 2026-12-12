package com.paysplit.api.rules;

import com.paysplit.api.allocation.AllocationRuleType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AllocationRuleRequest(
        @NotBlank @Size(max = 100) String name,
        @NotNull AllocationRuleType type,
        @Positive long value,
        @Min(1) @Max(10) int priority,
        boolean enabled,
        @NotBlank @Pattern(regexp = "LABEL|WALLET|BENEFICIARY") @Size(max = 30) String destinationType,
        @Size(max = 160) String destinationReference
) {
}
