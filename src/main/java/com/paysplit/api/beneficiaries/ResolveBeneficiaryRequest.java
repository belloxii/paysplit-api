package com.paysplit.api.beneficiaries;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ResolveBeneficiaryRequest(
        @NotBlank String bankCode,
        @NotBlank @Pattern(regexp = "^[0-9]{10}$") String accountNumber,
        @Pattern(regexp = "^(FAMILY|BILLS|SAVINGS|EDUCATION|HEALTH|BUSINESS|OTHER)$") String category) {
    public ResolveBeneficiaryRequest(String bankCode, String accountNumber) {
        this(bankCode, accountNumber, "OTHER");
    }
    public ResolveBeneficiaryRequest {
        if (category == null || category.isBlank()) category = "OTHER";
        else category = category.trim().toUpperCase(java.util.Locale.ROOT);
    }
}
