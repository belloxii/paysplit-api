package com.paysplit.api.deposits;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

public record SimulateDepositRequest(
        @Positive long amountMinor,
        @NotBlank @Pattern(regexp = "NGN") String currency
) {
}
