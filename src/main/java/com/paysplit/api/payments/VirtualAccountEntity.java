package com.paysplit.api.payments;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "virtual_account")
public class VirtualAccountEntity {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "tx_ref", nullable = false, unique = true, length = 80) private String txRef;
    @Column(name = "idempotency_key", nullable = false, length = 160) private String idempotencyKey;
    @Column(name = "payload_fingerprint", nullable = false, length = 128) private String payloadFingerprint;
    @Column(name = "amount_minor", nullable = false) private long amountMinor;
    @Column(nullable = false, length = 3) private String currency;
    @Column(name = "account_type", nullable = false, length = 20) private String accountType;
    @Column(name = "account_number", nullable = false, length = 20) private String accountNumber;
    @Column(name = "static_account_fingerprint", unique = true, length = 180) private String staticAccountFingerprint;
    @Column(name = "bank_name", nullable = false, length = 120) private String bankName;
    @Column(name = "provider_reference", length = 100) private String providerReference;
    @Column(name = "expiry_date", length = 80) private String expiryDate;
    @Column(length = 255) private String note;
    @Column(nullable = false, length = 30) private String status;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    protected VirtualAccountEntity() {}

    public VirtualAccountEntity(UUID userId, String txRef, String idempotencyKey,
            String fingerprint, long amountMinor, String accountNumber,
            String bankName, String providerReference, String expiryDate, String note) {
        this.id = UUID.randomUUID(); this.userId = userId; this.txRef = txRef;
        this.idempotencyKey = idempotencyKey; this.payloadFingerprint = fingerprint;
        this.amountMinor = amountMinor; this.currency = "NGN"; this.accountType = "DYNAMIC";
        this.accountNumber = accountNumber; this.bankName = bankName;
        this.providerReference = providerReference; this.expiryDate = expiryDate;
        this.note = note; this.status = "PENDING";
        this.createdAt = Instant.now(); this.updatedAt = this.createdAt;
    }

    public VirtualAccountEntity(UUID userId, String txRef, String idempotencyKey,
            String fingerprint, String accountNumber, String bankName,
            String providerReference, String note) {
        this.id = UUID.randomUUID(); this.userId = userId; this.txRef = txRef;
        this.idempotencyKey = idempotencyKey; this.payloadFingerprint = fingerprint;
        this.amountMinor = 0L; this.currency = "NGN"; this.accountType = "STATIC";
        this.accountNumber = accountNumber; this.bankName = bankName;
        this.staticAccountFingerprint = bankName.trim().toLowerCase(java.util.Locale.ROOT) + ":" + accountNumber.trim();
        this.providerReference = providerReference; this.expiryDate = null;
        this.note = note; this.status = "ACTIVE";
        this.createdAt = Instant.now(); this.updatedAt = this.createdAt;
    }

    public void markPaid() { if ("DYNAMIC".equals(accountType)) this.status = "PAID"; }
    public void markFailed() { if ("DYNAMIC".equals(accountType) && !"PAID".equals(status)) this.status = "FAILED"; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }
    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getTxRef() { return txRef; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getPayloadFingerprint() { return payloadFingerprint; }
    public long getAmountMinor() { return amountMinor; }
    public String getCurrency() { return currency; }
    public String getAccountType() { return accountType; }
    public String getAccountNumber() { return accountNumber; }
    public String getBankName() { return bankName; }
    public String getProviderReference() { return providerReference; }
    public String getExpiryDate() { return expiryDate; }
    public String getNote() { return note; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
