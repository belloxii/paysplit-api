package com.paysplit.api.deposits;

import java.util.UUID;

public record DepositAllocationResponse(
        UUID ruleId,
        String destinationName,
        long amountMinor,
        String currency,
        String status,
        String destinationType,
        String destinationReference
) {
    static DepositAllocationResponse from(AllocationEntryEntity entry) {
        return new DepositAllocationResponse(
                entry.getRuleId(),
                entry.getDestinationName(),
                entry.getAmountMinor(),
                entry.getCurrency(),
                entry.getStatus(),
                entry.getDestinationType(),
                entry.getDestinationReference()
        );
    }
}
