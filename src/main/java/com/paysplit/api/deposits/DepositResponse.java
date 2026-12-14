package com.paysplit.api.deposits;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record DepositResponse(
        UUID id,
        long amountMinor,
        String currency,
        String source,
        String status,
        Instant receivedAt,
        long totalAllocatedMinor,
        long remainingMinor,
        List<DepositAllocationResponse> allocations
) {
    public DepositResponse {
        allocations = List.copyOf(allocations);
    }
}
