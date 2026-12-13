package com.paysplit.api.transfers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.beneficiaries.BeneficiaryDataCrypto;
import com.paysplit.api.beneficiaries.BeneficiaryRepository;
import com.paysplit.api.deposits.AllocationEntryRepository;
import com.paysplit.api.deposits.AllocationRunRepository;
import com.paysplit.api.kyc.KycSessionEntity;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.notifications.NotificationService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.wallet.WalletService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class FlutterwaveTransferKycGateTest {
    @Test
    void blocksPayoutBeforeBeneficiaryLookupWhenLatestKycIsNotApproved() {
        String email = "pending-kyc@example.test";
        AppUser user = new AppUser(email, "hash", "Pending KYC User");
        AppUserRepository users = mock(AppUserRepository.class);
        BeneficiaryRepository beneficiaries = mock(BeneficiaryRepository.class);
        KycSessionRepository kycSessions = mock(KycSessionRepository.class);
        TransferRepository transfers = mock(TransferRepository.class);
        WalletService wallets = mock(WalletService.class);
        when(users.findByEmailIgnoreCase(email)).thenReturn(Optional.of(user));
        KycSessionEntity pending = new KycSessionEntity(user.getId(), "PSKYC-pending-transfer");
        pending.updateStatus("NEEDS_REVIEW");
        when(kycSessions.findFirstByUserIdOrderByCreatedAtDesc(user.getId())).thenReturn(Optional.of(pending));

        FlutterwaveTransferService service = new FlutterwaveTransferService(
                users, beneficiaries, kycSessions, mock(BeneficiaryDataCrypto.class),
                transfers, mock(AllocationEntryRepository.class), mock(AllocationRunRepository.class),
                wallets, mock(AuditEventService.class), mock(NotificationService.class),
                RestClient.builder(), "https://api.flutterwave.com/v3", "FLWSECK_TEST-secret");

        var error = assertThrows(ResponseStatusException.class,
                () -> service.create(email, "transfer-before-kyc",
                        new CreateTransferRequest(UUID.randomUUID(), UUID.randomUUID(), 5_000, "Test payout")));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verify(beneficiaries, never()).findByIdAndUserIdAndArchivedFalse(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        verify(transfers, never()).save(org.mockito.ArgumentMatchers.any());
        verify(wallets, never()).reserveTransfer(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyBoolean());
    }
}
