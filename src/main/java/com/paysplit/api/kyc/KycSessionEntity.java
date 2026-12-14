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
    @Column(name = "provider_status", length = 40) private String providerStatus;
    @Column(name = "id_type", length = 20) private String idType;
    @Column(name = "provider_overall_status") private Boolean providerOverallStatus;
    @Column(name = "aml_status") private Boolean amlStatus;
    @Column(name = "aml_cleared_after_review", nullable = false) private boolean amlClearedAfterReview;
    @Column(name = "aml_reviewed_by") private UUID amlReviewedBy;
    @Column(name = "aml_reviewed_at") private Instant amlReviewedAt;
    @Column(name = "aml_review_reason", length = 1000) private String amlReviewReason;
    @Column(name = "identity_checks_passed") private Boolean identityChecksPassed;
    @Column(name = "liveness_passed") private Boolean livenessPassed;
    @Column(name = "encrypted_nin", columnDefinition = "TEXT") private String encryptedNin;
    @Column(name = "nin_consent", nullable = false) private boolean ninConsent;
    @Column(name = "nin_provisioned", nullable = false) private boolean ninProvisioned;
    @Column(name = "nin_matches_dojah") private Boolean ninMatchesDojah;
    @Column(name = "encrypted_identity_number", columnDefinition = "TEXT") private String encryptedIdentityNumber;
    @Column(name = "captured_identity_type", length = 3) private String capturedIdentityType;
    @Column(name = "identity_consent", nullable = false) private boolean identityConsent;
    @Column(name = "identity_provisioned", nullable = false) private boolean identityProvisioned;
    @Column(name = "identity_matches_dojah") private Boolean identityMatchesDojah;
    protected KycSessionEntity() {}
    public KycSessionEntity(UUID userId, String referenceId) {
        this.id = UUID.randomUUID(); this.userId = userId; this.referenceId = referenceId;
        this.status = "IN_PROGRESS"; this.createdAt = Instant.now(); this.updatedAt = this.createdAt;
    }
    public void updateStatus(String status) {
        this.status = status;
        if (("APPROVED".equals(status) || "NEEDS_REVIEW".equals(status)
                || "FAILED".equals(status) || "REJECTED".equals(status) || "ABANDONED".equals(status) || "REVOKED".equals(status)) && completedAt == null) {
            completedAt = Instant.now();
        }
    }
    public void updateProviderSummary(String providerStatus, String idType, Boolean providerOverallStatus,
            Boolean amlStatus, Boolean identityChecksPassed, Boolean livenessPassed) {
        this.providerStatus = providerStatus == null ? null
                : providerStatus.substring(0, Math.min(providerStatus.length(), 40));
        this.idType = idType == null ? null : idType.substring(0, Math.min(idType.length(), 20)).toUpperCase(java.util.Locale.ROOT);
        this.providerOverallStatus = providerOverallStatus;
        this.amlStatus = amlStatus;
        this.identityChecksPassed = identityChecksPassed;
        this.livenessPassed = livenessPassed;
    }
    public void captureNin(String encryptedNin, boolean consent) {
        this.encryptedNin = encryptedNin;
        this.ninConsent = consent;
    }
    public void recordNinWebhookMatch(Boolean matches) { this.ninMatchesDojah = matches; }
    public void clearNinAfterProvisioning() { this.encryptedNin = null; this.ninConsent = false; this.ninProvisioned = true; }
    public void captureIdentity(String encryptedNumber, String type, boolean consent) {
        this.encryptedIdentityNumber = encryptedNumber;
        this.capturedIdentityType = type;
        this.identityConsent = consent;
        // Keep legacy NIN fields synchronized while existing installations roll forward.
        if ("NIN".equals(type)) captureNin(encryptedNumber, consent);
    }
    public void recordIdentityWebhookMatch(Boolean matches) { this.identityMatchesDojah = matches; }
    public void clearIdentityAfterProvisioning() {
        this.encryptedIdentityNumber = null; this.identityConsent = false; this.identityProvisioned = true;
        this.encryptedNin = null; this.ninConsent = false; this.ninProvisioned = true;
    }
    public String getEncryptedIdentityNumber() { return encryptedIdentityNumber != null ? encryptedIdentityNumber : encryptedNin; }
    public String getCapturedIdentityType() { return capturedIdentityType != null ? capturedIdentityType : "NIN"; }
    public boolean hasIdentityConsent() { return identityConsent || ninConsent; }
    public Boolean getIdentityMatchesDojah() { return identityMatchesDojah != null ? identityMatchesDojah : ninMatchesDojah; }
    public boolean isIdentityCaptured() { return identityProvisioned || ninProvisioned || (getEncryptedIdentityNumber() != null && !getEncryptedIdentityNumber().isBlank()); }
    public String getEncryptedNin() { return encryptedNin; }
    public boolean hasNinConsent() { return ninConsent; }
    public Boolean getNinMatchesDojah() { return ninMatchesDojah; }
    public boolean isNinCaptured() { return isIdentityCaptured(); }
    public void recordAmlClearance(UUID reviewerId, String reason) {
        if (!"NEEDS_REVIEW".equals(status)) throw new IllegalStateException("Only sessions awaiting manual review can have AML resolved.");
        if (!Boolean.FALSE.equals(amlStatus)) throw new IllegalStateException("Only an explicit failed AML result can be cleared after review.");
        if (amlClearedAfterReview) throw new IllegalStateException("AML has already been cleared after review.");
        this.amlClearedAfterReview = true;
        this.amlReviewedBy = reviewerId;
        this.amlReviewedAt = Instant.now();
        this.amlReviewReason = reason;
    }
    public boolean isAmlClearedAfterReview() { return amlClearedAfterReview; }
    public UUID getAmlReviewedBy() { return amlReviewedBy; }
    public Instant getAmlReviewedAt() { return amlReviewedAt; }
    public String getAmlReviewReason() { return amlReviewReason; }
    public void recordAdminReview(UUID reviewerId, String decision, String reason) {
        if (!"NEEDS_REVIEW".equals(status)) throw new IllegalStateException("Only sessions awaiting manual review can be decided.");
        if (!"APPROVED".equals(decision) && !"REJECTED".equals(decision)) throw new IllegalArgumentException("Unsupported KYC review decision.");
        this.status = decision;
        this.reviewedBy = reviewerId;
        this.reviewedAt = Instant.now();
        this.reviewReason = reason;
    }
    public void revokeApproval(UUID reviewerId, String reason) {
        if (!"APPROVED".equals(status)) {
            throw new IllegalStateException("Only an approved KYC session can be revoked.");
        }
        this.status = "REVOKED";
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
    public String getProviderStatus() { return providerStatus; }
    public String getIdType() { return idType; }
    public Boolean getProviderOverallStatus() { return providerOverallStatus; }
    public Boolean getAmlStatus() { return amlStatus; }
    public Boolean getIdentityChecksPassed() { return identityChecksPassed; }
    public Boolean getLivenessPassed() { return livenessPassed; }
}
