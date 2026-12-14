package com.paysplit.api.allocation;

public record AllocationRuleInput(
        String id,
        String name,
        AllocationRuleType type,
        long value,
        int priority,
        boolean enabled,
        String destinationType,
        String destinationReference
) {
    public AllocationRuleInput(String id, String name, AllocationRuleType type,
            long value, int priority, boolean enabled) {
        this(id, name, type, value, priority, enabled, "LABEL", null);
    }
}
