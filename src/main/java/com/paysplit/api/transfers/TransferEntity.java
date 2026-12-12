package com.paysplit.api.transfers;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payout_transfer")
public class TransferEntity {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "beneficiary_id", nullable = false) private UUID beneficiaryId;
    @Column(name = "wallet_account_id", nullable = false) private UUID walletAccountId;
    @Column(name = "amount_minor", nullable = false) private long amountMinor;
    @Column(nullable = false, length = 3) private String currency;
    @Column(nullable = false, unique = true, length = 80) private String reference;
    @Column(name = "idempotency_key", nullable = false, length = 160) private String idempotencyKey;
    @Column(name = "payload_fingerprint", nullable = false, length = 128) private String payloadFingerprint;
    @Column(name = "provider_transfer_id", length = 80) private String providerTransferId;
    @Column(nullable = false, length = 30) private String status;
    @Column(nullable = false, length = 180) private String narration;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    protected TransferEntity() {}
    public TransferEntity(UUID userId, UUID beneficiaryId, UUID walletAccountId,
            long amountMinor, String reference, String idempotencyKey,
            String fingerprint, String narration) {
        this.id = UUID.randomUUID(); this.userId = userId; this.beneficiaryId = beneficiaryId;
        this.walletAccountId = walletAccountId; this.amountMinor = amountMinor; this.currency = "NGN";
        this.reference = reference; this.idempotencyKey = idempotencyKey;
        this.payloadFingerprint = fingerprint; this.narration = narration;
        this.status = "INITIATED"; this.createdAt = Instant.now(); this.updatedAt = this.createdAt;
    }
    public void markPending(String providerId) { this.providerTransferId = providerId; this.status = "PENDING"; }
    public void markPendingReview() { this.status = "PENDING_REVIEW"; }
    public void markSuccessful(String providerId) { this.providerTransferId = providerId; this.status = "SUCCESSFUL"; }
    public void markFailed(String providerId) { this.providerTransferId = providerId; this.status = "FAILED"; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }
    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public UUID getBeneficiaryId() { return beneficiaryId; }
    public UUID getWalletAccountId() { return walletAccountId; }
    public long getAmountMinor() { return amountMinor; }
    public String getCurrency() { return currency; }
    public String getReference() { return reference; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getPayloadFingerprint() { return payloadFingerprint; }
    public String getProviderTransferId() { return providerTransferId; }
    public String getStatus() { return status; }
    public String getNarration() { return narration; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
