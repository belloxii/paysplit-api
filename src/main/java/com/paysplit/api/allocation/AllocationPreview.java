package com.paysplit.api.allocation;

import java.util.List;

public record AllocationPreview(
        long depositAmountMinor,
        long totalAllocatedMinor,
        long remainingMinor,
        List<AllocationLine> allocations
) {
    public AllocationPreview {
        allocations = List.copyOf(allocations);
    }
}
