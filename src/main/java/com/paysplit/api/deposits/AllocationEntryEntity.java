package com.paysplit.api.deposits;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.PreUpdate;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "allocation_entry")
public class AllocationEntryEntity {
    @Id private UUID id;
    @Column(name = "allocation_run_id", nullable = false) private UUID allocationRunId;
    @Column(name = "rule_id") private UUID ruleId;
    @Column(name = "destination_name", nullable = false, length = 100) private String destinationName;
    @Column(name = "destination_type", nullable = false, length = 30) private String destinationType;
    @Column(name = "destination_reference", length = 160) private String destinationReference;
    @Column(name = "amount_minor", nullable = false) private long amountMinor;
    @Column(nullable = false, length = 3) private String currency;
    @Column(nullable = false, length = 30) private String status;
    @Column(name = "transfer_id") private UUID transferId;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    protected AllocationEntryEntity() {}

    public AllocationEntryEntity(UUID allocationRunId, UUID ruleId, String destinationName,
            long amountMinor, String currency) {
        this(allocationRunId, ruleId, destinationName, amountMinor, currency, "LABEL", null, "SIMULATED");
    }
    public AllocationEntryEntity(UUID allocationRunId, UUID ruleId, String destinationName,
            long amountMinor, String currency, String status) {
        this(allocationRunId, ruleId, destinationName, amountMinor, currency, "LABEL", null, status);
    }
    public AllocationEntryEntity(UUID allocationRunId, UUID ruleId, String destinationName,
            long amountMinor, String currency, String destinationType,
            String destinationReference, String status) {
        this.id = UUID.randomUUID();
        this.allocationRunId = allocationRunId;
        this.ruleId = ruleId;
        this.destinationName = destinationName;
        this.amountMinor = amountMinor;
        this.currency = currency;
        this.destinationType = destinationType == null || destinationType.isBlank() ? "LABEL" : destinationType;
        this.destinationReference = destinationReference;
        this.status = status;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }
    public void markPosted() { this.status = "POSTED"; }
    public void markPendingTransfer() { this.status = "PENDING_TRANSFER"; }
    public void markProcessing() { this.status = "PROCESSING"; }
    public void markBlockedKyc() { this.status = "BLOCKED_KYC"; }
    public void markBlockedReview() { this.status = "BLOCKED_REVIEW"; }
    public void markTransfer(UUID id, String transferStatus) {
        this.transferId = id;
        this.status = transferStatus;
    }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }
    public UUID getId() { return id; }
    public UUID getAllocationRunId() { return allocationRunId; }
    public UUID getRuleId() { return ruleId; }
    public String getDestinationName() { return destinationName; }
    public String getDestinationType() { return destinationType; }
    public String getDestinationReference() { return destinationReference; }
    public long getAmountMinor() { return amountMinor; }
    public String getCurrency() { return currency; }
    public String getStatus() { return status; }
    public UUID getTransferId() { return transferId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
