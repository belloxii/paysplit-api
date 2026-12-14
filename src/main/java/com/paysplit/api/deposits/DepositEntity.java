package com.paysplit.api.deposits;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "deposit")
public class DepositEntity {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "amount_minor", nullable = false) private long amountMinor;
    @Column(nullable = false, length = 3) private String currency;
    @Column(nullable = false, length = 40) private String source;
    @Column(name = "external_reference", length = 160) private String externalReference;
    @Column(name = "idempotency_key", nullable = false, length = 160) private String idempotencyKey;
    @Column(name = "payload_fingerprint", nullable = false, length = 128) private String payloadFingerprint;
    @Column(nullable = false, length = 30) private String status;
    @Column(name = "received_at", nullable = false) private Instant receivedAt;
    protected DepositEntity() {}

    public DepositEntity(UUID userId, long amountMinor, String currency, String idempotencyKey, String payloadFingerprint) {
        this(userId, amountMinor, currency, "SIMULATED", null, idempotencyKey, payloadFingerprint, "SIMULATED");
    }

    public DepositEntity(UUID userId, long amountMinor, String currency, String source,
            String externalReference, String idempotencyKey, String payloadFingerprint, String status) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.amountMinor = amountMinor;
        this.currency = currency;
        this.source = source;
        this.externalReference = externalReference;
        this.idempotencyKey = idempotencyKey;
        this.payloadFingerprint = payloadFingerprint;
        this.status = status;
        this.receivedAt = Instant.now();
    }
    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public long getAmountMinor() { return amountMinor; }
    public String getCurrency() { return currency; }
    public String getSource() { return source; }
    public String getExternalReference() { return externalReference; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getPayloadFingerprint() { return payloadFingerprint; }
    public String getStatus() { return status; }
    public Instant getReceivedAt() { return receivedAt; }
}
