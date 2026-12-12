package com.paysplit.api.beneficiaries;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record BeneficiaryUpdateRequest(
        @NotBlank @Pattern(regexp = "^(FAMILY|PERSONAL|RENT|UTILITIES|EDUCATION|BILLS|OTHER|SAVINGS|HEALTH|BUSINESS)$") String category,
        @Size(max = 180) String narration) {
    public BeneficiaryUpdateRequest {
        category = category == null ? "OTHER" : category.trim().toUpperCase(java.util.Locale.ROOT);
        if (narration != null) narration = narration.trim().isBlank() ? null : narration.trim();
    }
}
