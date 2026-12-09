package com.paysplit.api.allocation;

public record AllocationRuleInput(
        String id,
        String name,
        AllocationRuleType type,
        long value,
        int priority,
        boolean enabled
) {
}
