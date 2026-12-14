package com.paysplit.api.wallet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "savings_wallet_metadata")
public class SavingsWalletMetadataEntity {
    @Id @Column(name = "wallet_account_id") private UUID walletAccountId;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(nullable = false, length = 30) private String category;
    @Column(name = "target_minor") private Long targetMinor;
    @Column(length = 240) private String description;
    @Column(nullable = false) private boolean archived;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    protected SavingsWalletMetadataEntity() {}

    public SavingsWalletMetadataEntity(UUID walletAccountId, UUID userId, String category,
            Long targetMinor, String description) {
        this.walletAccountId = walletAccountId;
        this.userId = userId;
        this.category = category;
        this.targetMinor = targetMinor;
        this.description = description;
        this.archived = false;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void update(String category, Long targetMinor, String description) {
        this.category = category;
        this.targetMinor = targetMinor;
        this.description = description;
    }

    public void archive() { this.archived = true; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }
    public UUID getWalletAccountId() { return walletAccountId; }
    public UUID getUserId() { return userId; }
    public String getCategory() { return category; }
    public Long getTargetMinor() { return targetMinor; }
    public String getDescription() { return description; }
    public boolean isArchived() { return archived; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
