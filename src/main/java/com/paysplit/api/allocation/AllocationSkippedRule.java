package com.paysplit.api.allocation;

public record AllocationSkippedRule(
        String ruleId,
        String name,
        long requestedAmountMinor,
        String reason
) {
}
