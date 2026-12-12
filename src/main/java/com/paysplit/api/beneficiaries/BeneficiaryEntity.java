package com.paysplit.api.beneficiaries;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "beneficiary")
public class BeneficiaryEntity {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "provider_id", nullable = false, unique = true, length = 80) private String providerId;
    @Column(name = "bank_code", nullable = false, length = 20) private String bankCode;
    @Column(name = "bank_name", nullable = false, length = 120) private String bankName;
    @Column(name = "account_name", nullable = false, length = 120) private String accountName;
    @Column(name = "account_hash", nullable = false, length = 64) private String accountHash;
    @Column(name = "account_number_encrypted", nullable = false, columnDefinition = "text") private String accountNumberEncrypted;
    @Column(nullable = false, length = 30) private String category = "OTHER";
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected BeneficiaryEntity() {}
    public BeneficiaryEntity(UUID userId, String providerId, String bankCode, String bankName,
            String accountName, String accountHash, String accountNumberEncrypted) {
        this(userId, providerId, bankCode, bankName, accountName, accountHash, accountNumberEncrypted, "OTHER");
    }
    public BeneficiaryEntity(UUID userId, String providerId, String bankCode, String bankName,
            String accountName, String accountHash, String accountNumberEncrypted, String category) {
        this.id = UUID.randomUUID(); this.userId = userId; this.providerId = providerId;
        this.bankCode = bankCode; this.bankName = bankName; this.accountName = accountName;
        this.accountHash = accountHash; this.accountNumberEncrypted = accountNumberEncrypted;
        this.category = category == null || category.isBlank() ? "OTHER" : category;
        this.createdAt = Instant.now();
    }
    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getProviderId() { return providerId; }
    public String getBankCode() { return bankCode; }
    public String getBankName() { return bankName; }
    public String getAccountName() { return accountName; }
    public String getAccountHash() { return accountHash; }
    public String getAccountNumberEncrypted() { return accountNumberEncrypted; }
    public String getCategory() { return category; }
    public Instant getCreatedAt() { return createdAt; }
}
