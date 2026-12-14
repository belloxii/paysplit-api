package com.paysplit.api.admin;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.kyc.KycSessionEntity;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.notifications.NotificationService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminKycReviewService {
    private final AppUserRepository users;
    private final KycSessionRepository sessions;
    private final AuditEventService audit;
    private final NotificationService notifications;
    private final AmlEnforcementSettingsService amlSettings;

    public AdminKycReviewService(AppUserRepository users, KycSessionRepository sessions,
            AuditEventService audit, NotificationService notifications,
            AmlEnforcementSettingsService amlSettings) {
        this.users = users;
        this.sessions = sessions;
        this.audit = audit;
        this.notifications = notifications;
        this.amlSettings = amlSettings;
    }

    @Transactional(readOnly = true)
    public ReviewPage pendingReviews(String adminEmail, int page, int size) {
        requireAdmin(adminEmail);
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Page must be zero or greater and size must be between 1 and 100.");
        }
        Page<KycSessionEntity> result = sessions.findAllByStatusOrderByCreatedAtAsc(
                "NEEDS_REVIEW", PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "createdAt")));
        List<ReviewItem> items = result.getContent().stream().map(session -> {
            AppUser user = users.findById(session.getUserId()).orElse(null);
            if (user == null) return null;
            return new ReviewItem(session.getId(), user.getId(), user.getFullName(), user.getEmail(),
                    session.getReferenceId(), session.getStatus(), session.getCreatedAt(),
                    session.getCompletedAt(), session.getProviderStatus(), session.getIdType(), session.getProviderOverallStatus(),
                    session.getAmlStatus(), session.isAmlClearedAfterReview(), session.getAmlReviewedBy(),
                    session.getAmlReviewedAt(), session.getAmlReviewReason(),
                    session.getIdentityChecksPassed(), session.getLivenessPassed(), session.getIdentityMatchesDojah());
        }).filter(item -> item != null).toList();
        return new ReviewPage(items, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), amlSettings.isEnabled());
    }

    @Transactional
    public ReviewDecision decide(String adminEmail, UUID sessionId, String decision, String reason) {
        AppUser admin = requireAdmin(adminEmail);
        String normalizedDecision = decision == null ? "" : decision.trim().toUpperCase();
        String normalizedReason = reason == null ? "" : reason.trim();
        if (!normalizedDecision.equals("APPROVE") && !normalizedDecision.equals("REJECT")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Decision must be APPROVE or REJECT.");
        }
        if (normalizedReason.isBlank() || normalizedReason.length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A review reason between 1 and 1000 characters is required.");
        }

        KycSessionEntity session = sessions.findByIdForUpdate(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "KYC review not found."));
        if (!"NEEDS_REVIEW".equals(session.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This KYC session is no longer awaiting manual review.");
        }
        if (normalizedDecision.equals("APPROVE") && Boolean.FALSE.equals(session.getIdentityMatchesDojah())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The captured NIN/BVN does not match Dojah government identity evidence. This session cannot be approved; reject it and ask the user to restart verification with the correct identity.");
        }
        boolean amlEnforcementEnabled = amlSettings.isEnabled();
        if (normalizedDecision.equals("APPROVE")) {
            if (!Boolean.TRUE.equals(session.getProviderOverallStatus())
                    || !Boolean.TRUE.equals(session.getIdentityChecksPassed())
                    || !Boolean.TRUE.equals(session.getLivenessPassed())
                    || !Boolean.TRUE.equals(session.getIdentityMatchesDojah())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Approval requires successful provider, identity, liveness and government ID match checks.");
            }
            if (amlEnforcementEnabled && !Boolean.TRUE.equals(session.getAmlStatus()) && !session.isAmlClearedAfterReview()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Dojah AML screening has not passed or been formally cleared after compliance review.");
            }
        }

        boolean demoAmlBypass = normalizedDecision.equals("APPROVE") && !amlSettings.isEnabled()\n                && !Boolean.TRUE.equals(session.getAmlStatus()) && !session.isAmlClearedAfterReview();\n        String nextStatus = normalizedDecision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        session.recordAdminReview(admin.getId(), nextStatus, normalizedReason);
        audit.record(admin.getId(), "KYC_SESSION", session.getId(),
                demoAmlBypass ? "ADMIN_KYC_REVIEW_APPROVED_DEMO_AML_BYPASS" : "ADMIN_KYC_REVIEW_DECIDED",
                Map.of("targetUserId", session.getUserId().toString(),
                        "decision", normalizedDecision, "reason", normalizedReason,
                        "demoAmlBypass", demoAmlBypass,
                        "originalProviderAmlStatus", String.valueOf(session.getAmlStatus())));

        String title = normalizedDecision.equals("APPROVE")
                ? "Identity verification approved" : "Identity verification not approved";
        String body = normalizedDecision.equals("APPROVE")
                ? (demoAmlBypass ? "DEMO APPROVAL: AML enforcement was disabled in the isolated demo environment. " : "Your identity verification has been approved after manual compliance review. ") + normalizedReason
                : "Your identity verification was not approved after manual compliance review. " + normalizedReason;
        notifications.createTransactional(session.getUserId(), "KYC", title, body);

        return new ReviewDecision(session.getId(), session.getUserId(), nextStatus,
                admin.getId(), session.getReviewedAt(), session.getReviewReason());
    }

    @Transactional
    public AmlClearanceResult clearAmlAfterReview(String adminEmail, UUID sessionId, String reason) {
        AppUser admin = requireAdmin(adminEmail);
        String normalizedReason = reason == null ? "" : reason.trim();
        if (normalizedReason.isBlank() || normalizedReason.length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A compliance review reason between 1 and 1000 characters is required.");
        }
        KycSessionEntity session = sessions.findByIdForUpdate(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "KYC review not found."));
        if (!"NEEDS_REVIEW".equals(session.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a KYC session awaiting manual review can have AML resolved.");
        }
        if (!Boolean.FALSE.equals(session.getAmlStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only an explicit failed AML result can be cleared. Missing or pending AML results cannot be overridden.");
        }
        if (!Boolean.TRUE.equals(session.getProviderOverallStatus())
                || !Boolean.TRUE.equals(session.getIdentityChecksPassed())
                || !Boolean.TRUE.equals(session.getLivenessPassed())
                || !Boolean.TRUE.equals(session.getIdentityMatchesDojah())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "AML can only be cleared after review when provider, identity, liveness and government ID match checks have passed.");
        }
        try {
            session.recordAmlClearance(admin.getId(), normalizedReason);
        } catch (IllegalStateException error) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, error.getMessage());
        }
        audit.record(admin.getId(), "KYC_SESSION", session.getId(), "ADMIN_KYC_AML_CLEARED_AFTER_REVIEW",
                Map.of("targetUserId", session.getUserId().toString(),
                        "referenceId", session.getReferenceId(),
                        "providerAmlStatus", String.valueOf(session.getAmlStatus()),
                        "reviewStatus", "CLEARED_AFTER_REVIEW",
                        "reason", normalizedReason));
        return new AmlClearanceResult(session.getId(), session.getUserId(),
                "CLEARED_AFTER_REVIEW", admin.getId(), session.getAmlReviewedAt(), normalizedReason);
    }

    @Transactional
    public RevocationResult revokeApproval(String adminEmail, UUID userId, String reason) {
        AppUser admin = requireAdmin(adminEmail);
        String normalizedReason = reason == null ? "" : reason.trim();
        if (normalizedReason.isBlank() || normalizedReason.length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A revocation reason between 1 and 1000 characters is required.");
        }
        if (!users.existsById(userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found.");
        }
        KycSessionEntity latest = sessions.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "This user has no KYC approval to revoke."));
        KycSessionEntity session = sessions.findByIdForUpdate(latest.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "KYC session not found."));
        if (!"APPROVED".equals(session.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only the user's latest approved KYC session can be revoked.");
        }

        session.revokeApproval(admin.getId(), normalizedReason);
        audit.record(admin.getId(), "KYC_SESSION", session.getId(), "ADMIN_KYC_APPROVAL_REVOKED",
                Map.of("targetUserId", userId.toString(),
                        "referenceId", session.getReferenceId(), "reason", normalizedReason));
        notifications.createTransactional(userId, "KYC", "Identity verification approval revoked",
                "Your PaySplit identity verification approval has been revoked by an administrator. "
                        + "Reason: " + normalizedReason
                        + " You must complete identity verification again before using restricted financial features.");

        return new RevocationResult(session.getId(), userId, session.getStatus(),
                admin.getId(), session.getReviewedAt(), session.getReviewReason());
    }

    private AppUser requireAdmin(String email) {
        AppUser admin = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!"ADMIN".equalsIgnoreCase(admin.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access is required.");
        }
        return admin;
    }

    public record ReviewItem(UUID sessionId, UUID userId, String fullName, String email,
            String referenceId, String status, Instant createdAt, Instant completedAt,
            String providerStatus, String idType, Boolean providerOverallStatus, Boolean amlStatus,
            boolean amlClearedAfterReview, UUID amlReviewedBy, Instant amlReviewedAt, String amlReviewReason,
            Boolean identityChecksPassed, Boolean livenessPassed, Boolean identityMatchesDojah) {}
    public record ReviewPage(List<ReviewItem> content, int page, int size,
            long totalElements, int totalPages, boolean amlEnforcementEnabled) {}
    public record ReviewDecision(UUID sessionId, UUID userId, String status,
            UUID reviewedBy, Instant reviewedAt, String reason) {}
    public record RevocationResult(UUID sessionId, UUID userId, String status,
            UUID revokedBy, Instant revokedAt, String reason) {}
    public record AmlClearanceResult(UUID sessionId, UUID userId, String amlReviewStatus,
            UUID reviewedBy, Instant reviewedAt, String reason) {}
}
