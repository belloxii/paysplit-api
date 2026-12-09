package com.paysplit.api.deposits;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "allocation_entry")
public class AllocationEntryEntity {
    @Id private UUID id;
    @Column(name = "allocation_run_id", nullable = false) private UUID allocationRunId;
    @Column(name = "rule_id") private UUID ruleId;
    @Column(name = "destination_name", nullable = false, length = 100) private String destinationName;
    @Column(name = "amount_minor", nullable = false) private long amountMinor;
    @Column(nullable = false, length = 3) private String currency;
    @Column(nullable = false, length = 30) private String status;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected AllocationEntryEntity() {}

    public AllocationEntryEntity(UUID allocationRunId, UUID ruleId, String destinationName, long amountMinor, String currency) {
        this(allocationRunId, ruleId, destinationName, amountMinor, currency, "SIMULATED");
    }
    public AllocationEntryEntity(UUID allocationRunId, UUID ruleId, String destinationName, long amountMinor, String currency, String status) {
        this.id = UUID.randomUUID();
        this.allocationRunId = allocationRunId;
        this.ruleId = ruleId;
        this.destinationName = destinationName;
        this.amountMinor = amountMinor;
        this.currency = currency;
        this.status = status;
        this.createdAt = Instant.now();
    }
    public void markPosted() { this.status = "POSTED"; }
    public UUID getId() { return id; }
    public UUID getAllocationRunId() { return allocationRunId; }
    public UUID getRuleId() { return ruleId; }
    public String getDestinationName() { return destinationName; }
    public long getAmountMinor() { return amountMinor; }
    public String getCurrency() { return currency; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
