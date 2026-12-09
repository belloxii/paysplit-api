package com.paysplit.api.payments;
import jakarta.validation.constraints.Positive;
public record CreatePaymentRequest(@Positive long amountMinor) {}
