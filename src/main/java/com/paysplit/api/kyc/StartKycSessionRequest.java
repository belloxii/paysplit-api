package com.paysplit.api.kyc;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record StartKycSessionRequest(
        @NotBlank @Pattern(regexp = "NIN|BVN", message = "Choose NIN or BVN.")
        String identityType,
        @NotBlank @Pattern(regexp = "[0-9]{11}", message = "Enter a valid 11-digit identity number.")
        String identityNumber,
        @AssertTrue(message = "Consent is required to securely store your identity number and use it for KYC and account provisioning.")
        boolean consent) {
    public StartKycSessionRequest {
        if (identityType != null) identityType = identityType.toUpperCase(java.util.Locale.ROOT);
    }
}
