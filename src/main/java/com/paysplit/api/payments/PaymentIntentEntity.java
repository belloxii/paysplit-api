package com.paysplit.api.payments;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_intent")
public class PaymentIntentEntity {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "tx_ref", nullable = false, unique = true, length = 80) private String txRef;
    @Column(name = "idempotency_key", nullable = false, length = 160) private String idempotencyKey;
    @Column(name = "payload_fingerprint", nullable = false, length = 128) private String payloadFingerprint;
    @Column(name = "amount_minor", nullable = false) private long amountMinor;
    @Column(nullable = false, length = 3) private String currency;
    @Column(nullable = false, length = 30) private String status;
    @Column(name = "checkout_url", columnDefinition = "text") private String checkoutUrl;
    @Column(name = "provider_transaction_id", length = 80) private String providerTransactionId;
    @Column(name = "admin_initiated_by") private UUID adminInitiatedBy;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    protected PaymentIntentEntity() {}

    public PaymentIntentEntity(UUID userId, String txRef, String idempotencyKey,
            String payloadFingerprint, long amountMinor, String currency) {
        this(userId, txRef, idempotencyKey, payloadFingerprint, amountMinor, currency, null);
    }

    public PaymentIntentEntity(UUID userId, String txRef, String idempotencyKey,
            String payloadFingerprint, long amountMinor, String currency, UUID adminInitiatedBy) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.txRef = txRef;
        this.idempotencyKey = idempotencyKey;
        this.payloadFingerprint = payloadFingerprint;
        this.amountMinor = amountMinor;
        this.currency = currency;
        this.adminInitiatedBy = adminInitiatedBy;
        this.status = "INITIATED";
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void setCheckoutUrl(String checkoutUrl) { this.checkoutUrl = checkoutUrl; }
    public void setProviderTransactionId(String providerTransactionId) { this.providerTransactionId = providerTransactionId; }
    public void markSuccessful(String providerTransactionId) {
        this.status = "SUCCESSFUL";
        this.providerTransactionId = providerTransactionId;
    }
    public void markFailed() { if (!"SUCCESSFUL".equals(status)) this.status = "FAILED"; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getTxRef() { return txRef; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getPayloadFingerprint() { return payloadFingerprint; }
    public long getAmountMinor() { return amountMinor; }
    public String getCurrency() { return currency; }
    public String getStatus() { return status; }
    public String getCheckoutUrl() { return checkoutUrl; }
    public String getProviderTransactionId() { return providerTransactionId; }\n    public UUID getAdminInitiatedBy() { return adminInitiatedBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
