package com.paysplit.api.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "journal_transaction")
public class JournalTransactionEntity {
    @Id private UUID id;
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 180) private String idempotencyKey;
    @Column(name = "payload_fingerprint", nullable = false, length = 128) private String payloadFingerprint;
    @Column(name = "reference_type", nullable = false, length = 40) private String referenceType;
    @Column(name = "reference_id") private UUID referenceId;
    @Column(nullable = false, length = 3) private String currency;
    @Column(nullable = false, length = 240) private String description;
    @Column(nullable = false, length = 12) private String status;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "posted_at") private Instant postedAt;
    protected JournalTransactionEntity() {}
    public JournalTransactionEntity(String idempotencyKey, String payloadFingerprint,
            String referenceType, UUID referenceId, String currency, String description) {
        this.id = UUID.randomUUID();
        this.idempotencyKey = idempotencyKey;
        this.payloadFingerprint = payloadFingerprint;
        this.referenceType = referenceType;
        this.referenceId = referenceId;
        this.currency = currency;
        this.description = description;
        this.status = "DRAFT";
        this.createdAt = Instant.now();
    }
    public void markPosted() {
        if (!"DRAFT".equals(status)) throw new IllegalStateException("Only a draft journal can be posted.");
        this.status = "POSTED";
        this.postedAt = Instant.now();
    }
    public UUID getId() { return id; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getPayloadFingerprint() { return payloadFingerprint; }
    public String getReferenceType() { return referenceType; }
    public UUID getReferenceId() { return referenceId; }
    public String getCurrency() { return currency; }
    public String getDescription() { return description; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPostedAt() { return postedAt; }
}
