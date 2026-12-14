package com.paysplit.api.salary;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record SalaryCycleResponse(UUID id, LocalDate cycleDate, String executionType,
        long amountMinor, long allocatedMinor, long remainingMinor, String status,
        UUID depositId, UUID manualAllocationRunId, Instant processedAt) {
    public static SalaryCycleResponse from(SalaryCycleEntity entity) {
        return new SalaryCycleResponse(entity.getId(), entity.getCycleDate(), entity.getExecutionType(),
                entity.getAmountMinor(), entity.getAllocatedMinor(), entity.getRemainingMinor(),
                entity.getStatus(), entity.getDepositId(), entity.getManualAllocationRunId(), entity.getProcessedAt());
    }
}