package com.paysplit.api.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.kyc.KycSessionEntity;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.notifications.NotificationService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class AdminKycReviewServiceTest {
    private AppUserRepository users;
    private KycSessionRepository sessions;
    private AuditEventService audit;
    private NotificationService notifications;
    private AmlEnforcementSettingsService amlSettings;
    private AdminKycReviewService service;
    private AppUser admin;
    private UUID adminId;
    private UUID userId;
    private UUID sessionId;
    private KycSessionEntity session;

    @BeforeEach
    void setUp() {
        users = mock(AppUserRepository.class);
        sessions = mock(KycSessionRepository.class);
        audit = mock(AuditEventService.class);
        notifications = mock(NotificationService.class);
        amlSettings = mock(AmlEnforcementSettingsService.class);\n        when(amlSettings.isEnabled()).thenReturn(true);\n        service = new AdminKycReviewService(users, sessions, audit, notifications, amlSettings);
        admin = mock(AppUser.class);
        adminId = UUID.randomUUID();
        userId = UUID.randomUUID();
        sessionId = UUID.randomUUID();
        when(admin.getId()).thenReturn(adminId);
        when(admin.getRole()).thenReturn("ADMIN");
        when(users.findByEmailIgnoreCase("admin@paysplit.test")).thenReturn(Optional.of(admin));
        session = new KycSessionEntity(userId, "PSKYC-review-test");
        sessionId = session.getId();
        session.updateStatus("NEEDS_REVIEW");
        session.updateProviderSummary("completed", "NIN", true, true, true, true);
        session.recordIdentityWebhookMatch(true);
        when(sessions.findByIdForUpdate(sessionId)).thenReturn(Optional.of(session));
    }

    @Test
    void approvesPendingReviewAndNotifiesUser() {
        var result = service.decide("admin@paysplit.test", sessionId, "APPROVE", "AML alert manually cleared.");

        assertEquals("APPROVED", result.status());
        assertEquals(adminId, result.reviewedBy());
        assertEquals("AML alert manually cleared.", result.reason());
        verify(audit).record(eq(adminId), eq("KYC_SESSION"), eq(sessionId),
                eq("ADMIN_KYC_REVIEW_DECIDED"), any(Map.class));
        verify(notifications).createTransactional(eq(userId), eq("KYC"),
                eq("Identity verification approved"), any(String.class));
    }

    @Test
    void rejectsSecondDecisionForTheSameSession() {
        service.decide("admin@paysplit.test", sessionId, "REJECT", "Compliance concern remains.");

        assertThrows(ResponseStatusException.class,
                () -> service.decide("admin@paysplit.test", sessionId, "APPROVE", "Second decision."));
        verify(notifications).createTransactional(eq(userId), eq("KYC"),
                eq("Identity verification not approved"), any(String.class));
    }

    @Test
    void rejectsNonAdminEvenIfServiceIsCalledDirectly() {
        AppUser ordinaryUser = mock(AppUser.class);
        when(ordinaryUser.getRole()).thenReturn("USER");
        when(users.findByEmailIgnoreCase("user@paysplit.test")).thenReturn(Optional.of(ordinaryUser));

        assertThrows(ResponseStatusException.class,
                () -> service.pendingReviews("user@paysplit.test", 0, 20));
        verify(sessions, never()).findAllByStatusOrderByCreatedAtAsc(any(String.class), any());
    }

    @Test
    void requiresAReason() {
        assertThrows(ResponseStatusException.class,
                () -> service.decide("admin@paysplit.test", sessionId, "APPROVE", "  "));
        verify(notifications, never()).createTransactional(any(UUID.class), any(String.class), any(String.class), any(String.class));
    }

    @Test
    void revokesLatestApprovedKycAndAuditsAndNotifiesUser() {
        session.recordAdminReview(adminId, "APPROVED", "Identity verified.");
        when(users.existsById(userId)).thenReturn(true);
        when(sessions.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(session));
        when(sessions.findByIdForUpdate(sessionId)).thenReturn(Optional.of(session));

        var result = service.revokeApproval("admin@paysplit.test", userId, "Compliance review found new adverse information.");

        assertEquals("REVOKED", result.status());
        assertEquals(adminId, result.revokedBy());
        assertEquals("Compliance review found new adverse information.", result.reason());
        verify(audit).record(eq(adminId), eq("KYC_SESSION"), eq(sessionId),
                eq("ADMIN_KYC_APPROVAL_REVOKED"), any(Map.class));
        verify(notifications).createTransactional(eq(userId), eq("KYC"),
                eq("Identity verification approval revoked"), any(String.class));
    }

    @Test
    void refusesToRevokeNonApprovedLatestKyc() {
        when(users.existsById(userId)).thenReturn(true);
        when(sessions.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(session));
        when(sessions.findByIdForUpdate(sessionId)).thenReturn(Optional.of(session));

        assertThrows(ResponseStatusException.class,
                () -> service.revokeApproval("admin@paysplit.test", userId, "Reason."));
        verify(notifications, never()).createTransactional(
                any(UUID.class), any(String.class), any(String.class), any(String.class));
    }

    @Test
    void reviewQueueExposesOnlyBooleanIdentityMatchEvidence() {
        AppUser target = mock(AppUser.class);
        when(target.getId()).thenReturn(userId);
        when(target.getFullName()).thenReturn("KYC User");
        when(target.getEmail()).thenReturn("kyc-user@paysplit.test");
        session.recordIdentityWebhookMatch(false);
        when(sessions.findAllByStatusOrderByCreatedAtAsc(eq("NEEDS_REVIEW"), any()))
                .thenReturn(new PageImpl<>(java.util.List.of(session), PageRequest.of(0, 20), 1));
        when(users.findById(userId)).thenReturn(Optional.of(target));

        var page = service.pendingReviews("admin@paysplit.test", 0, 20);

        assertEquals(Boolean.FALSE, page.content().get(0).identityMatchesDojah());
    }


    @Test
    void clearsExplicitAmlFailureOnlyAfterAllOtherChecksPassAndAuditsDecision() {
        session.updateProviderSummary("completed", "NIN", true, false, true, true);
        session.recordIdentityWebhookMatch(true);

        var result = service.clearAmlAfterReview("admin@paysplit.test", sessionId,
                "Reviewed screening details; confirmed false positive. Case COM-2026-104.");

        assertEquals("CLEARED_AFTER_REVIEW", result.amlReviewStatus());
        assertEquals(adminId, result.reviewedBy());
        assertEquals(false, session.getAmlStatus(), "Original Dojah result must remain unchanged.");
        verify(audit).record(eq(adminId), eq("KYC_SESSION"), eq(sessionId),
                eq("ADMIN_KYC_AML_CLEARED_AFTER_REVIEW"), any(Map.class));
    }

    @Test
    void refusesAmlClearanceWhenIdentityOrLivenessChecksHaveNotPassed() {
        session.updateProviderSummary("completed", "NIN", true, false, false, true);
        session.recordIdentityWebhookMatch(true);

        assertThrows(ResponseStatusException.class,
                () -> service.clearAmlAfterReview("admin@paysplit.test", sessionId,
                        "Reviewed possible false positive."));
        assertEquals(false, session.getAmlStatus());
        verify(audit, never()).record(any(UUID.class), any(String.class), any(UUID.class),
                any(String.class), any(Map.class));
    }

    @Test
    void allowsApprovalAfterAmlIsClearedAndRetainsOriginalProviderResult() {
        session.updateProviderSummary("completed", "NIN", true, false, true, true);
        session.recordIdentityWebhookMatch(true);
        service.clearAmlAfterReview("admin@paysplit.test", sessionId,
                "Compliance review confirmed false positive. Case COM-2026-105.");

        var result = service.decide("admin@paysplit.test", sessionId, "APPROVE",
                "All mandatory checks passed; AML false positive formally resolved.");

        assertEquals("APPROVED", result.status());
        assertEquals(false, session.getAmlStatus());
        verify(notifications).createTransactional(eq(userId), eq("KYC"),
                eq("Identity verification approved"), any(String.class));
    }

    @Test
    void refusesApprovalUntilFailedAmlIsClearedAfterReview() {
        session.updateProviderSummary("completed", "NIN", true, false, true, true);
        session.recordIdentityWebhookMatch(true);

        assertThrows(ResponseStatusException.class,
                () -> service.decide("admin@paysplit.test", sessionId, "APPROVE",
                        "Approve without AML clearance."));
        assertEquals("NEEDS_REVIEW", session.getStatus());
    }

    @Test
    void refusesManualApprovalWhenCapturedIdentityExplicitlyMismatchesDojah() {
        session.recordIdentityWebhookMatch(false);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.decide("admin@paysplit.test", sessionId, "APPROVE",
                        "Attempted manual approval of mismatched identity."));
        assertEquals(409, error.getStatusCode().value());
        assertEquals("The captured NIN/BVN does not match Dojah government identity evidence. This session cannot be approved; reject it and ask the user to restart verification with the correct identity.", error.getReason());
        assertEquals("NEEDS_REVIEW", session.getStatus());
        verify(notifications, never()).createTransactional(
                any(UUID.class), any(String.class), any(String.class), any(String.class));
    }

}\n
    @Test
    void allowsDemoApprovalWithFailedAmlOnlyWhenEnforcementIsDisabledAndAuditsBypass() {
        session.updateProviderSummary("completed", "NIN", true, false, true, true);
        session.recordIdentityWebhookMatch(true);
        when(amlSettings.isEnabled()).thenReturn(false);

        var result = service.decide("admin@paysplit.test", sessionId, "APPROVE",
                "Demo-only approval for test flow.");

        assertEquals("APPROVED", result.status());
        verify(audit).record(eq(adminId), eq("KYC_SESSION"), eq(sessionId),
                eq("ADMIN_KYC_REVIEW_APPROVED_DEMO_AML_BYPASS"), any(Map.class));
    }

    @Test
    void demoAmlBypassDoesNotSkipIdentityOrLivenessChecks() {
        session.updateProviderSummary("completed", "NIN", true, false, false, true);
        session.recordIdentityWebhookMatch(true);
        when(amlSettings.isEnabled()).thenReturn(false);

        assertThrows(ResponseStatusException.class,
                () -> service.decide("admin@paysplit.test", sessionId, "APPROVE",
                        "Attempted demo approval without liveness."));
        assertEquals("NEEDS_REVIEW", session.getStatus());
    }


