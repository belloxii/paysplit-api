package com.paysplit.api.auth;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "account_action_token")
public class AccountActionTokenEntity {
    @Id private UUID id;
    @Column(name="user_id", nullable=false) private UUID userId;
    @Column(name="token_hash", nullable=false, unique=true, length=64) private String tokenHash;
    @Column(name="purpose", nullable=false, length=32) private String purpose;
    @Column(name="expires_at", nullable=false) private Instant expiresAt;
    @Column(name="consumed_at") private Instant consumedAt;
    @Column(name="created_at", nullable=false) private Instant createdAt;
    protected AccountActionTokenEntity() {}
    public AccountActionTokenEntity(UUID userId, String tokenHash, String purpose, Instant expiresAt) {
        this.id=UUID.randomUUID(); this.userId=userId; this.tokenHash=tokenHash; this.purpose=purpose;
        this.expiresAt=expiresAt; this.createdAt=Instant.now();
    }
    public boolean isUsable(String expectedPurpose, Instant now) {
        return purpose.equals(expectedPurpose) && consumedAt == null && expiresAt.isAfter(now);
    }
    public UUID getUserId() { return userId; }
    public void consume() { consumedAt=Instant.now(); }
}