package com.paysplit.api.wallet;

import jakarta.validation.constraints.Positive;

public record ManualAllocationRequest(@Positive long amountMinor) {}
