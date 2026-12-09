package com.paysplit.api.payments;

import jakarta.validation.constraints.Positive;

public record CreateFlutterwaveCheckoutRequest(@Positive long amountMinor) {}
