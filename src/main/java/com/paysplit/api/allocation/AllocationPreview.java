package com.paysplit.api.allocation;

import java.util.List;

public record AllocationPreview(
        long depositAmountMinor,
        long totalAllocatedMinor,
        long remainingMinor,
        List<AllocationLine> allocations,
        List<AllocationSkippedRule> skippedRules
) {
    public AllocationPreview {
        allocations = List.copyOf(allocations);
        skippedRules = List.copyOf(skippedRules);
    }

    public AllocationPreview(long depositAmountMinor, long totalAllocatedMinor,
            long remainingMinor, List<AllocationLine> allocations) {
        this(depositAmountMinor, totalAllocatedMinor, remainingMinor, allocations, List.of());
    }
}
