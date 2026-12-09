package com.paysplit.api.salary;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record SalaryScheduleResponse(UUID id, String frequency, LocalDate nextPayDate,
        Long expectedAmountMinor, boolean active, String notes, Instant createdAt, Instant updatedAt) {
    public static SalaryScheduleResponse from(SalaryScheduleEntity entity, String notes) {
        return new SalaryScheduleResponse(entity.getId(), entity.getFrequency(), entity.getNextPayDate(),
                entity.getExpectedAmountMinor(), entity.isActive(), entity.getNotes(), entity.getCreatedAt(), entity.getUpdatedAt());
    }
}