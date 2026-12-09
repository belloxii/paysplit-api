package com.paysplit.api.deposits;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "allocation_run")
public class AllocationRunEntity {
    @Id private UUID id;
    @Column(name = "deposit_id", nullable = false, unique = true) private UUID depositId;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "total_allocated_minor", nullable = false) private long totalAllocatedMinor;
    @Column(name = "remaining_minor", nullable = false) private long remainingMinor;
    @Column(nullable = false, length = 30) private String status;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected AllocationRunEntity() {}

    public AllocationRunEntity(UUID depositId, UUID userId, long totalAllocatedMinor, long remainingMinor) {
        this(depositId, userId, totalAllocatedMinor, remainingMinor, "SIMULATED");
    }
    public AllocationRunEntity(UUID depositId, UUID userId, long totalAllocatedMinor, long remainingMinor, String status) {
        this.id = UUID.randomUUID();
        this.depositId = depositId;
        this.userId = userId;
        this.totalAllocatedMinor = totalAllocatedMinor;
        this.remainingMinor = remainingMinor;
        this.status = status;
        this.createdAt = Instant.now();
    }
    public void markPosted() { this.status = "POSTED"; }
    public void markPendingTransfers() { this.status = "PENDING_TRANSFERS"; }
    public void markCompletedWithExceptions() { this.status = "COMPLETED_WITH_EXCEPTIONS"; }
    public UUID getId() { return id; }
    public UUID getDepositId() { return depositId; }
    public UUID getUserId() { return userId; }
    public long getTotalAllocatedMinor() { return totalAllocatedMinor; }
    public long getRemainingMinor() { return remainingMinor; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
