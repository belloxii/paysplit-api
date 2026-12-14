package com.paysplit.api.wallet;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ManualAllocationResponse(UUID id, long amountMinor,
        long totalAllocatedMinor, long remainingMinor, String status,
        Instant createdAt, List<Entry> entries) {
    public record Entry(UUID id, String destinationName, long amountMinor, String status) {}
    public ManualAllocationResponse { entries = List.copyOf(entries); }
    public static ManualAllocationResponse from(ManualAllocationRunEntity run, List<ManualAllocationEntryEntity> entries) {
        return new ManualAllocationResponse(run.getId(), run.getAmountMinor(),
                run.getTotalAllocatedMinor(), run.getRemainingMinor(), run.getStatus(),
                run.getCreatedAt(), entries.stream().map(e -> new Entry(e.getId(),
                        e.getDestinationName(), e.getAmountMinor(), e.getStatus())).toList());
    }
}
