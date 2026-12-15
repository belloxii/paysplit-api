package com.paysplit.api.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_account")
public class LedgerAccountEntity {
    @Id private UUID id;
    @Column(name = "account_code", nullable = false, length = 100) private String accountCode;
    @Column(nullable = false, length = 160) private String name;
    @Column(name = "account_type", nullable = false, length = 20) private String accountType;
    @Column(nullable = false, length = 3) private String currency;
    @Column(name = "wallet_account_id", unique = true) private UUID walletAccountId;
    @Column(name = "system_account", nullable = false) private boolean systemAccount;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected LedgerAccountEntity() {}
    public LedgerAccountEntity(String accountCode, String name, String accountType, String currency,
            UUID walletAccountId, boolean systemAccount) {
        this.id = UUID.randomUUID();
        this.accountCode = accountCode;
        this.name = name;
        this.accountType = accountType;
        this.currency = currency;
        this.walletAccountId = walletAccountId;
        this.systemAccount = systemAccount;
        this.createdAt = Instant.now();
    }
    public UUID getId() { return id; }
    public String getAccountCode() { return accountCode; }
    public String getName() { return name; }
    public String getAccountType() { return accountType; }
    public String getCurrency() { return currency; }
    public UUID getWalletAccountId() { return walletAccountId; }
    public boolean isSystemAccount() { return systemAccount; }
}
