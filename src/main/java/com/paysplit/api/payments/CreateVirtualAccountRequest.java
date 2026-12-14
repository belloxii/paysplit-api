package com.paysplit.api.payments;

import jakarta.validation.constraints.Positive;

public record CreateVirtualAccountRequest(@Positive long amountMinor) {}
