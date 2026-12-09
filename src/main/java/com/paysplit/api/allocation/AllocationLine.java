package com.paysplit.api.allocation;

public record AllocationLine(
        String ruleId,
        String name,
        long amountMinor
) {
}
