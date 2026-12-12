package com.paysplit.api.kyc;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "kyc_session")
public class KycSessionEntity {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "reference_id", nullable = false, unique = true, length = 100) private String referenceId;
    @Column(nullable = false, length = 30) private String status;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    @Column(name = "completed_at") private Instant completedAt;
    @Column(name = "reviewed_by") private UUID reviewedBy;
    @Column(name = "reviewed_at") private Instant reviewedAt;
    @Column(name = "review_reason", length = 1000) private String reviewReason;
    protected KycSessionEntity() {}
    public KycSessionEntity(UUID userId, String referenceId) {
        this.id = UUID.randomUUID(); this.userId = userId; this.referenceId = referenceId;
        this.status = "IN_PROGRESS"; this.createdAt = Instant.now(); this.updatedAt = this.createdAt;
    }
    public void updateStatus(String status) {
        this.status = status;
        if (("APPROVED".equals(status) || "NEEDS_REVIEW".equals(status)
                || "FAILED".equals(status) || "REJECTED".equals(status) || "ABANDONED".equals(status)) && completedAt == null) {
            completedAt = Instant.now();
        }
    }
    public void recordAdminReview(UUID reviewerId, String decision, String reason) {
        if (!"NEEDS_REVIEW".equals(status)) throw new IllegalStateException("Only sessions awaiting manual review can be decided.");
        if (!"APPROVED".equals(decision) && !"REJECTED".equals(decision)) throw new IllegalArgumentException("Unsupported KYC review decision.");
        this.status = decision;
        this.reviewedBy = reviewerId;
        this.reviewedAt = Instant.now();
        this.reviewReason = reason;
    }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }
    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getReferenceId() { return referenceId; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public UUID getReviewedBy() { return reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public String getReviewReason() { return reviewReason; }
}
