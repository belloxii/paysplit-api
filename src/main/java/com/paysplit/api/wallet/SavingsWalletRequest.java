package com.paysplit.api.wallet;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SavingsWalletRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Pattern(regexp = "GENERAL|EMERGENCY|RENT|EDUCATION|HEALTH|TRAVEL|FAMILY|OTHER") String category,
        Long targetMinor,
        @Size(max = 240) String description
) {
}
