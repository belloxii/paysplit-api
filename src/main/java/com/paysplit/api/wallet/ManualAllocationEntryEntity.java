package com.paysplit.api.wallet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "manual_allocation_entry")
public class ManualAllocationEntryEntity {
    @Id private UUID id;
    @Column(name = "run_id", nullable = false) private UUID runId;
    @Column(name = "rule_id") private UUID ruleId;
    @Column(name = "destination_name", nullable = false, length = 100) private String destinationName;
    @Column(name = "amount_minor", nullable = false) private long amountMinor;
    @Column(nullable = false, length = 30) private String status;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected ManualAllocationEntryEntity() {}
    public ManualAllocationEntryEntity(UUID runId, UUID ruleId, String destinationName, long amountMinor) {
        this(runId, ruleId, destinationName, amountMinor, "POSTED");
    }
    public ManualAllocationEntryEntity(UUID runId, UUID ruleId, String destinationName,
            long amountMinor, String status) {
        this.id = UUID.randomUUID(); this.runId = runId; this.ruleId = ruleId;
        this.destinationName = destinationName; this.amountMinor = amountMinor;
        this.status = status; this.createdAt = Instant.now();
    }
    public UUID getId() { return id; }
    public UUID getRunId() { return runId; }
    public UUID getRuleId() { return ruleId; }
    public String getDestinationName() { return destinationName; }
    public long getAmountMinor() { return amountMinor; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
