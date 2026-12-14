package com.paysplit.api.beneficiaries;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ResolveBeneficiaryRequest(
        @NotBlank @Size(max = 20) String bankCode,
        @NotBlank @Pattern(regexp = "^[0-9]{10}$") String accountNumber,
        @Pattern(regexp = "^(FAMILY|PERSONAL|RENT|UTILITIES|EDUCATION|BILLS|OTHER|SAVINGS|HEALTH|BUSINESS)$") String category,
        @Size(max = 180) String narration) {
    public ResolveBeneficiaryRequest(String bankCode, String accountNumber) {
        this(bankCode, accountNumber, "OTHER", null);
    }
    public ResolveBeneficiaryRequest(String bankCode, String accountNumber, String category) {
        this(bankCode, accountNumber, category, null);
    }
    public ResolveBeneficiaryRequest {
        if (category == null || category.isBlank()) category = "OTHER";
        else category = category.trim().toUpperCase(java.util.Locale.ROOT);
        if (narration != null) narration = narration.trim().isBlank() ? null : narration.trim();
    }
}
