package com.paysplit.api.kyc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.beneficiaries.BeneficiaryDataCrypto;
import com.paysplit.api.notifications.NotificationService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class DojahKycServiceTest {
    @Test
    void rejectsNewSessionWhileManualReviewIsPending() {
        AppUserRepository users = mock(AppUserRepository.class);
        KycSessionRepository sessions = mock(KycSessionRepository.class);
        AppUser user = mock(AppUser.class);
        UUID userId = UUID.randomUUID();
        when(user.getId()).thenReturn(userId);
        when(users.findByEmailIgnoreCase("a@b.com")).thenReturn(Optional.of(user));
        KycSessionEntity pending = new KycSessionEntity(userId, "PSKYC-test");
        pending.updateStatus("NEEDS_REVIEW");
        when(sessions.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(pending));
        DojahKycService service = new DojahKycService(users, sessions, mock(AuditEventService.class),
                mock(NotificationService.class), mock(BeneficiaryDataCrypto.class), "widget", "app", "key");

        var error = assertThrows(ResponseStatusException.class,
                () -> service.startOrResume("a@b.com", "NIN", "12345678901", true));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(sessions, never()).save(any());
    }

    @Test
    void serializesWebhookAndRoutesFailedAmlToManualReview() throws Exception {
        AppUserRepository users = mock(AppUserRepository.class);
        KycSessionRepository sessions = mock(KycSessionRepository.class);
        AuditEventService audit = mock(AuditEventService.class);
        NotificationService notifications = mock(NotificationService.class);
        UUID userId = UUID.randomUUID();
        KycSessionEntity session = new KycSessionEntity(userId, "PSKYC-webhook");
        when(sessions.findByReferenceIdForUpdate("PSKYC-webhook")).thenReturn(Optional.of(session));
        DojahKycService service = new DojahKycService(users, sessions, audit, notifications,
                mock(BeneficiaryDataCrypto.class), "widget", "app", "key");
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree("""
                {
                  "reference_id":"PSKYC-webhook",
                  "verification_status":"completed",
                  "status":true,
                  "aml":{"status":false},
                  "data":{"nin":{"status":true},"selfie":{"status":true}},
                  "id_type":"NIN"
                }
                """);

        service.processWebhook(payload);

        assertEquals("NEEDS_REVIEW", session.getStatus());
        assertFalse(session.getAmlStatus());
        verify(sessions, times(1)).findByReferenceIdForUpdate("PSKYC-webhook");
        verify(notifications).createTransactional(userId, "KYC",
                "Identity verification update", "Your Dojah verification status is now needs review.");
    }

    @Test
    void delayedOngoingWebhookCannotMovePendingSessionBackwards() throws Exception {
        KycSessionRepository sessions = mock(KycSessionRepository.class);
        NotificationService notifications = mock(NotificationService.class);
        KycSessionEntity session = new KycSessionEntity(UUID.randomUUID(), "PSKYC-pending");
        session.updateStatus("PENDING");
        when(sessions.findByReferenceIdForUpdate("PSKYC-pending")).thenReturn(Optional.of(session));
        DojahKycService service = new DojahKycService(mock(AppUserRepository.class), sessions,
                mock(AuditEventService.class), notifications, mock(BeneficiaryDataCrypto.class),
                "widget", "app", "key");
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree("""
                {"reference_id":"PSKYC-pending","verification_status":"ongoing"}
                """);

        service.processWebhook(payload);

        assertEquals("PENDING", session.getStatus());
        verify(notifications, never()).create(any(), any(), any(), any());
    }

    @Test
    void lateProviderWebhookCannotOverwriteManualDecision() throws Exception {
        KycSessionRepository sessions = mock(KycSessionRepository.class);
        NotificationService notifications = mock(NotificationService.class);
        KycSessionEntity session = new KycSessionEntity(UUID.randomUUID(), "PSKYC-reviewed");
        session.updateStatus("NEEDS_REVIEW");
        session.recordAdminReview(UUID.randomUUID(), "APPROVED", "Reviewed evidence.");
        when(sessions.findByReferenceIdForUpdate("PSKYC-reviewed")).thenReturn(Optional.of(session));
        DojahKycService service = new DojahKycService(mock(AppUserRepository.class), sessions,
                mock(AuditEventService.class), notifications, mock(BeneficiaryDataCrypto.class),
                "widget", "app", "key");
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree("""
                {"reference_id":"PSKYC-reviewed","verification_status":"failed"}
                """);

        service.processWebhook(payload);

        assertEquals("APPROVED", session.getStatus());
        verify(notifications, never()).create(any(), any(), any(), any());
    }

    @Test
    void doesNotRestartAlreadyApprovedKycOrOverwriteCapturedIdentity() {
        AppUserRepository users = mock(AppUserRepository.class);
        KycSessionRepository sessions = mock(KycSessionRepository.class);
        AppUser user = mock(AppUser.class);
        UUID userId = UUID.randomUUID();
        when(user.getId()).thenReturn(userId);
        when(users.findByEmailIgnoreCase("approved@paysplit.test")).thenReturn(Optional.of(user));
        KycSessionEntity approved = new KycSessionEntity(userId, "PSKYC-approved");
        approved.updateStatus("APPROVED");
        when(sessions.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(approved));
        DojahKycService service = new DojahKycService(users, sessions, mock(AuditEventService.class),
                mock(NotificationService.class), mock(BeneficiaryDataCrypto.class), "widget", "app", "key");

        var error = assertThrows(ResponseStatusException.class,
                () -> service.startOrResume("approved@paysplit.test", "NIN", "12345678901", true));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(sessions, never()).save(any());
    }


    @Test
    void completedFlowWithMismatchedCapturedIdentityRequiresManualReview() throws Exception {
        KycSessionRepository sessions = mock(KycSessionRepository.class);
        NotificationService notifications = mock(NotificationService.class);
        BeneficiaryDataCrypto crypto = mock(BeneficiaryDataCrypto.class);
        KycSessionEntity session = new KycSessionEntity(UUID.randomUUID(), "PSKYC-identity-mismatch");
        session.captureIdentity("encrypted-id", "NIN", true);
        when(crypto.decrypt("encrypted-id")).thenReturn("12345678901");
        when(sessions.findByReferenceIdForUpdate("PSKYC-identity-mismatch")).thenReturn(Optional.of(session));
        DojahKycService service = new DojahKycService(mock(AppUserRepository.class), sessions,
                mock(AuditEventService.class), notifications, crypto, "widget", "app", "key");
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree("""
                {
                  "reference_id":"PSKYC-identity-mismatch",
                  "verification_status":"completed",
                  "status":true,
                  "aml":{"status":true},
                  "id_type":"NIN",
                  "data":{
                    "nin":{"status":true},
                    "selfie":{"status":true},
                    "government_data":{"data":{"nin":{"entity":{"nin":"10987654321"}}}}
                  }
                }
                """);

        service.processWebhook(payload);

        assertEquals("NEEDS_REVIEW", session.getStatus());
        assertEquals(Boolean.FALSE, session.getIdentityMatchesDojah());
        verify(notifications).createTransactional(session.getUserId(), "KYC",
                "Identity verification update", "Your Dojah verification status is now needs review.");
    }


    @Test
    void completedFlowAutoApprovesOnlyWhenCapturedIdentityAlsoMatches() throws Exception {
        KycSessionRepository sessions = mock(KycSessionRepository.class);
        NotificationService notifications = mock(NotificationService.class);
        BeneficiaryDataCrypto crypto = mock(BeneficiaryDataCrypto.class);
        KycSessionEntity session = new KycSessionEntity(UUID.randomUUID(), "PSKYC-identity-match");
        session.captureIdentity("encrypted-id", "NIN", true);
        when(crypto.decrypt("encrypted-id")).thenReturn("12345678901");
        when(sessions.findByReferenceIdForUpdate("PSKYC-identity-match")).thenReturn(Optional.of(session));
        DojahKycService service = new DojahKycService(mock(AppUserRepository.class), sessions,
                mock(AuditEventService.class), notifications, crypto, "widget", "app", "key");
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree("""
                {
                  "reference_id":"PSKYC-identity-match",
                  "verification_status":"completed",
                  "status":true,
                  "aml":{"status":true},
                  "id_type":"NIN",
                  "data":{
                    "nin":{"status":true},
                    "selfie":{"status":true},
                    "government_data":{"data":{"nin":{"entity":{"nin":"12345678901"}}}}
                  }
                }
                """);

        service.processWebhook(payload);

        assertEquals("APPROVED", session.getStatus());
        assertEquals(Boolean.TRUE, session.getIdentityMatchesDojah());
        verify(notifications).createTransactional(session.getUserId(), "KYC",
                "Identity verification update", "Your Dojah verification status is now approved.");
    }


    @Test
    void duplicatePendingWebhookDoesNotCreateDuplicateNotifications() throws Exception {
        KycSessionRepository sessions = mock(KycSessionRepository.class);
        NotificationService notifications = mock(NotificationService.class);
        UUID userId = UUID.randomUUID();
        KycSessionEntity session = new KycSessionEntity(userId, "PSKYC-duplicate-pending");
        when(sessions.findByReferenceIdForUpdate("PSKYC-duplicate-pending")).thenReturn(Optional.of(session));
        DojahKycService service = new DojahKycService(mock(AppUserRepository.class), sessions,
                mock(AuditEventService.class), notifications, mock(BeneficiaryDataCrypto.class),
                "widget", "app", "key");
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree("""
                {"reference_id":"PSKYC-duplicate-pending","verification_status":"pending"}
                """);

        service.processWebhook(payload);
        service.processWebhook(payload);

        assertEquals("PENDING", session.getStatus());
        verify(notifications, times(1)).create(userId, "KYC",
                "Identity verification update", "Your Dojah verification status is now pending.");
    }


    @Test
    void doesNotReplaceIdentityCapturedByAnActiveSession() {
        AppUserRepository users = mock(AppUserRepository.class);
        KycSessionRepository sessions = mock(KycSessionRepository.class);
        BeneficiaryDataCrypto crypto = mock(BeneficiaryDataCrypto.class);
        AppUser user = mock(AppUser.class);
        UUID userId = UUID.randomUUID();
        when(user.getId()).thenReturn(userId);
        when(users.findByEmailIgnoreCase("active@paysplit.test")).thenReturn(Optional.of(user));
        KycSessionEntity active = new KycSessionEntity(userId, "PSKYC-active-identity");
        active.captureIdentity("encrypted-bvn", "BVN", true);
        when(sessions.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(active));
        when(sessions.findFirstByUserIdAndStatusInOrderByCreatedAtDesc(eq(userId), any()))
                .thenReturn(Optional.of(active));
        when(crypto.decrypt("encrypted-bvn")).thenReturn("12345678901");
        DojahKycService service = new DojahKycService(users, sessions, mock(AuditEventService.class),
                mock(NotificationService.class), crypto, "bvn-widget", "app", "key");

        var error = assertThrows(ResponseStatusException.class,
                () -> service.startOrResume("active@paysplit.test", "NIN", "12345678901", true));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals("BVN", active.getCapturedIdentityType());
        verify(crypto, never()).encrypt(any());
    }

    @Test
    void usesOneConfiguredWidgetForBothNinAndBvnSessions() {
        AppUserRepository users = mock(AppUserRepository.class);
        KycSessionRepository sessions = mock(KycSessionRepository.class);
        BeneficiaryDataCrypto crypto = mock(BeneficiaryDataCrypto.class);
        AppUser ninUser = mock(AppUser.class);
        AppUser bvnUser = mock(AppUser.class);
        UUID ninUserId = UUID.randomUUID();
        UUID bvnUserId = UUID.randomUUID();
        when(ninUser.getId()).thenReturn(ninUserId);
        when(bvnUser.getId()).thenReturn(bvnUserId);
        when(users.findByEmailIgnoreCase("nin@paysplit.test")).thenReturn(Optional.of(ninUser));
        when(users.findByEmailIgnoreCase("bvn@paysplit.test")).thenReturn(Optional.of(bvnUser));
        when(sessions.findFirstByUserIdOrderByCreatedAtDesc(ninUserId)).thenReturn(Optional.empty());
        when(sessions.findFirstByUserIdOrderByCreatedAtDesc(bvnUserId)).thenReturn(Optional.empty());
        when(sessions.findFirstByUserIdAndStatusInOrderByCreatedAtDesc(any(), any())).thenReturn(Optional.empty());
        when(sessions.save(any(KycSessionEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(crypto.encrypt("12345678901")).thenReturn("encrypted-identity");
        DojahKycService service = new DojahKycService(users, sessions, mock(AuditEventService.class),
                mock(NotificationService.class), crypto, "shared-dojah-widget", "app", "key");

        KycSessionResponse ninResponse = service.startOrResume("nin@paysplit.test", "NIN", "12345678901", true);
        KycSessionResponse bvnResponse = service.startOrResume("bvn@paysplit.test", "BVN", "12345678901", true);

        assertEquals("shared-dojah-widget", ninResponse.widgetId());
        assertEquals("shared-dojah-widget", bvnResponse.widgetId());
        assertEquals("NIN", ninResponse.identityType());
        assertEquals("BVN", bvnResponse.identityType());
    }

    @Test
    void matchesBvnAgainstNestedDojahGovernmentEvidence() throws Exception {
        KycSessionRepository sessions = mock(KycSessionRepository.class);
        NotificationService notifications = mock(NotificationService.class);
        BeneficiaryDataCrypto crypto = mock(BeneficiaryDataCrypto.class);
        KycSessionEntity session = new KycSessionEntity(UUID.randomUUID(), "PSKYC-bvn-match");
        session.captureIdentity("encrypted-bvn", "BVN", true);
        when(crypto.decrypt("encrypted-bvn")).thenReturn("12345678901");
        when(sessions.findByReferenceIdForUpdate("PSKYC-bvn-match")).thenReturn(Optional.of(session));
        DojahKycService service = new DojahKycService(mock(AppUserRepository.class), sessions,
                mock(AuditEventService.class), notifications, crypto, "bvn-widget", "app", "key");
        var payload = new com.fasterxml.jackson.databind.ObjectMapper().readTree("""
                {
                  "reference_id":"PSKYC-bvn-match",
                  "verification_status":"completed",
                  "status":true,
                  "aml":{"status":true},
                  "id_type":"BVN",
                  "verification_type":"BVN",
                  "data":{"bvn":{"status":true},"selfie":{"status":true},
                    "government_data":{"data":{"bvn":{"entity":{"bvn":"12345678901"}}}}}
                }
                """);

        service.processWebhook(payload);

        assertEquals("APPROVED", session.getStatus());
        assertEquals(Boolean.TRUE, session.getIdentityMatchesDojah());
    }
}
