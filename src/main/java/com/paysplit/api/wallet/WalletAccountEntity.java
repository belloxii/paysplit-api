package com.paysplit.api.wallet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallet_account")
public class WalletAccountEntity {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(nullable = false, length = 100) private String name;
    @Column(nullable = false, length = 20) private String type;
    @Column(nullable = false, length = 3) private String currency;
    @Column(name = "balance_minor", nullable = false) private long balanceMinor;
    @Version @Column(nullable = false) private long version;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    protected WalletAccountEntity() {}
    public WalletAccountEntity(UUID userId, String name, String type) {
        this.id = UUID.randomUUID(); this.userId = userId; this.name = name;
        this.type = type; this.currency = "NGN"; this.balanceMinor = 0;
        this.createdAt = Instant.now(); this.updatedAt = this.createdAt;
    }
    public void rename(String name) {
        if (name == null || name.isBlank() || name.trim().length() > 100)
            throw new IllegalArgumentException("Wallet name must contain 1 to 100 characters.");
        this.name = name.trim(); this.updatedAt = Instant.now();
    }
    public void credit(long amountMinor) {
        if (amountMinor <= 0) throw new IllegalArgumentException("Credit must be positive.");
        balanceMinor = Math.addExact(balanceMinor, amountMinor); updatedAt = Instant.now();
    }
    public void debit(long amountMinor) {
        if (amountMinor <= 0 || amountMinor > balanceMinor) throw new IllegalArgumentException("Insufficient wallet balance.");
        balanceMinor -= amountMinor; updatedAt = Instant.now();
    }
    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getName() { return name; }
    public String getType() { return type; }
    public String getCurrency() { return currency; }
    public long getBalanceMinor() { return balanceMinor; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
