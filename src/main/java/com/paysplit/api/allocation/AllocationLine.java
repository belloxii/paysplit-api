package com.paysplit.api.allocation;

public record AllocationLine(
        String ruleId,
        String name,
        long amountMinor,
        String destinationType,
        String destinationReference
) {
    public AllocationLine(String ruleId, String name, long amountMinor) {
        this(ruleId, name, amountMinor, "LABEL", null);
    }
}
