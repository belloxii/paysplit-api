package com.paysplit.api.kyc;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record StartKycSessionRequest(
        @NotBlank @Pattern(regexp = "[0-9]{11}", message = "Enter a valid 11-digit NIN.")
        String nin,
        @AssertTrue(message = "Consent is required to securely store your NIN and use it for KYC and account provisioning.")
        boolean consent) {}
