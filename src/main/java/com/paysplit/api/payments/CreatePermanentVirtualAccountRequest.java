package com.paysplit.api.payments;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record CreatePermanentVirtualAccountRequest(
        @NotBlank @Pattern(regexp = "BVN|NIN", message = "Choose BVN or NIN.")
        String identityType,
        @NotBlank @Pattern(regexp = "[0-9]{11}", message = "Enter a valid 11-digit identity number.")
        String identityNumber,
        @AssertTrue(message = "Consent is required to send this identifier to Flutterwave.")
        boolean consent) {}
