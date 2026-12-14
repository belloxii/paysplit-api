package com.paysplit.api.salary;

import jakarta.validation.constraints.Positive;

public record RunSalaryCycleRequest(@Positive long amountMinor) {}