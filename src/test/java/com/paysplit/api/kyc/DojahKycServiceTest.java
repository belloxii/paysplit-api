package com.paysplit.api.kyc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.beneficiaries.BeneficiaryDataCrypto;
import com.paysplit.api.notifications.NotificationService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.Optional;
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
}
