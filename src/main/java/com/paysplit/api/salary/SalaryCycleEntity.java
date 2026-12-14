package com.paysplit.api.salary;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "salary_cycle")
public class SalaryCycleEntity {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "schedule_id") private UUID scheduleId;
    @Column(name = "deposit_id", unique = true) private UUID depositId;
    @Column(name = "manual_allocation_run_id", unique = true) private UUID manualAllocationRunId;
    @Column(name = "cycle_date", nullable = false) private LocalDate cycleDate;
    @Column(name = "execution_type", nullable = false, length = 20) private String executionType;
    @Column(name = "amount_minor", nullable = false) private long amountMinor;
    @Column(name = "allocated_minor", nullable = false) private long allocatedMinor;
    @Column(name = "remaining_minor", nullable = false) private long remainingMinor;
    @Column(nullable = false, length = 30) private String status;
    @Column(name = "idempotency_key", nullable = false, length = 160) private String idempotencyKey;
    @Column(name = "processed_at", nullable = false) private Instant processedAt;
    protected SalaryCycleEntity() {}
    public SalaryCycleEntity(UUID userId, UUID scheduleId, UUID depositId, UUID manualRunId,
            LocalDate cycleDate, String executionType, long amountMinor, long allocatedMinor,
            long remainingMinor, String status, String idempotencyKey) {
        this.id = UUID.randomUUID(); this.userId = userId; this.scheduleId = scheduleId;
        this.depositId = depositId; this.manualAllocationRunId = manualRunId; this.cycleDate = cycleDate;
        this.executionType = executionType; this.amountMinor = amountMinor; this.allocatedMinor = allocatedMinor;
        this.remainingMinor = remainingMinor; this.status = status; this.idempotencyKey = idempotencyKey;
        this.processedAt = Instant.now();
    }
    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public UUID getScheduleId() { return scheduleId; }
    public UUID getDepositId() { return depositId; }
    public UUID getManualAllocationRunId() { return manualAllocationRunId; }
    public LocalDate getCycleDate() { return cycleDate; }
    public String getExecutionType() { return executionType; }
    public long getAmountMinor() { return amountMinor; }
    public long getAllocatedMinor() { return allocatedMinor; }
    public long getRemainingMinor() { return remainingMinor; }
    public String getStatus() { return status; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public Instant getProcessedAt() { return processedAt; }
}