package com.paysplit.api.payments;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public record VerifyFlutterwaveRequest(@NotBlank String txRef, @Positive long transactionId) {}
