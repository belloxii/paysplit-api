package com.paysplit.api.wallet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "manual_allocation_run")
public class ManualAllocationRunEntity {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "wallet_account_id", nullable = false) private UUID walletAccountId;
    @Column(name = "amount_minor", nullable = false) private long amountMinor;
    @Column(name = "total_allocated_minor", nullable = false) private long totalAllocatedMinor;
    @Column(name = "remaining_minor", nullable = false) private long remainingMinor;
    @Column(name = "idempotency_key", nullable = false, length = 160) private String idempotencyKey;
    @Column(name = "payload_fingerprint", nullable = false, length = 128) private String payloadFingerprint;
    @Column(nullable = false, length = 30) private String status;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected ManualAllocationRunEntity() {}
    public ManualAllocationRunEntity(UUID userId, UUID walletAccountId, long amountMinor,
            long allocated, long remaining, String idempotencyKey, String fingerprint) {
        this.id = UUID.randomUUID(); this.userId = userId; this.walletAccountId = walletAccountId;
        this.amountMinor = amountMinor; this.totalAllocatedMinor = allocated; this.remainingMinor = remaining;
        this.idempotencyKey = idempotencyKey; this.payloadFingerprint = fingerprint;
        this.status = "POSTED"; this.createdAt = Instant.now();
    }
    public void markPendingTransfers() { this.status = "PENDING_TRANSFERS"; }
    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public UUID getWalletAccountId() { return walletAccountId; }
    public long getAmountMinor() { return amountMinor; }
    public long getTotalAllocatedMinor() { return totalAllocatedMinor; }
    public long getRemainingMinor() { return remainingMinor; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getPayloadFingerprint() { return payloadFingerprint; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
