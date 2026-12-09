package com.paysplit.api.wallet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallet_ledger_entry")
public class WalletLedgerEntryEntity {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "wallet_account_id", nullable = false) private UUID walletAccountId;
    @Column(name = "entry_type", nullable = false, length = 12) private String entryType;
    @Column(name = "amount_minor", nullable = false) private long amountMinor;
    @Column(nullable = false, length = 3) private String currency;
    @Column(name = "reference_type", nullable = false, length = 30) private String referenceType;
    @Column(name = "reference_id", nullable = false) private UUID referenceId;
    @Column(name = "idempotency_key", nullable = false, length = 160) private String idempotencyKey;
    @Column(nullable = false, length = 180) private String description;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected WalletLedgerEntryEntity() {}
    public WalletLedgerEntryEntity(UUID userId, UUID walletAccountId, String entryType,
            long amountMinor, String referenceType, UUID referenceId,
            String idempotencyKey, String description) {
        this.id = UUID.randomUUID(); this.userId = userId; this.walletAccountId = walletAccountId;
        this.entryType = entryType; this.amountMinor = amountMinor; this.currency = "NGN";
        this.referenceType = referenceType; this.referenceId = referenceId;
        this.idempotencyKey = idempotencyKey; this.description = description; this.createdAt = Instant.now();
    }
    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public UUID getWalletAccountId() { return walletAccountId; }
    public String getEntryType() { return entryType; }
    public long getAmountMinor() { return amountMinor; }
    public String getCurrency() { return currency; }
    public String getReferenceType() { return referenceType; }
    public UUID getReferenceId() { return referenceId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
}
