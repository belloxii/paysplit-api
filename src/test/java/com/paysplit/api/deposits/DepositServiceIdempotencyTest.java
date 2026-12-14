package com.paysplit.api.deposits;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.allocation.AllocationCalculator;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.notifications.NotificationService;
import com.paysplit.api.rules.AllocationRuleRepository;
import com.paysplit.api.salary.SalaryCycleService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.wallet.WalletService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class DepositServiceIdempotencyTest {
    @Test
    void repeatedVerifiedProviderWebhookReturnsPriorDepositWithoutCreditingWalletAgain() throws Exception {
        AppUser user = new AppUser("customer@example.test", "hash", "Customer");
        DepositRepository deposits = org.mockito.Mockito.mock(DepositRepository.class);
        AllocationRunRepository runs = org.mockito.Mockito.mock(AllocationRunRepository.class);
        AllocationEntryRepository entries = org.mockito.Mockito.mock(AllocationEntryRepository.class);
        WalletService wallets = org.mockito.Mockito.mock(WalletService.class);
        AppUserRepository users = org.mockito.Mockito.mock(AppUserRepository.class);
        when(users.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));

        String txRef = "provider-duplicate-ref";
        long amountMinor = 125_050L;
        String key = "flutterwave:" + txRef;
        String fingerprint = fingerprint(user.getId(), amountMinor, "NGN");
        DepositEntity prior = new DepositEntity(user.getId(), amountMinor, "NGN",
                "FLUTTERWAVE", txRef, key, fingerprint, "SUCCESSFUL");
        AllocationRunEntity priorRun = org.mockito.Mockito.mock(AllocationRunEntity.class);
        when(priorRun.getId()).thenReturn(java.util.UUID.randomUUID());
        when(priorRun.getTotalAllocatedMinor()).thenReturn(100_000L);
        when(priorRun.getRemainingMinor()).thenReturn(25_050L);
        when(deposits.findByUserIdAndIdempotencyKey(user.getId(), key)).thenReturn(Optional.of(prior));
        when(runs.findByDepositId(prior.getId())).thenReturn(Optional.of(priorRun));
        when(entries.findAllByAllocationRunIdOrderByCreatedAtAsc(priorRun.getId())).thenReturn(List.of());

        DepositService service = new DepositService(users, deposits,
                org.mockito.Mockito.mock(AllocationRuleRepository.class), runs, entries,
                org.mockito.Mockito.mock(AllocationCalculator.class),
                org.mockito.Mockito.mock(AuditEventService.class), wallets,
                org.mockito.Mockito.mock(NotificationService.class),
                org.mockito.Mockito.mock(SalaryCycleService.class),
                org.mockito.Mockito.mock(KycSessionRepository.class));

        DepositResponse first = service.recordFlutterwaveDeposit(user.getEmail(), txRef, amountMinor);
        DepositResponse duplicate = service.recordFlutterwaveDeposit(user.getEmail(), txRef, amountMinor);

        assertEquals(prior.getId(), first.id());
        assertEquals(first.id(), duplicate.id());
        verify(deposits, never()).save(any(DepositEntity.class));
        verify(runs, never()).save(any(AllocationRunEntity.class));
        verify(wallets, never()).postVerifiedDeposit(any(), any(), any(), any());
    }

    @Test
    void rejectsProviderReferenceReusedForDifferentAmount() throws Exception {
        AppUser user = new AppUser("customer@example.test", "hash", "Customer");
        DepositRepository deposits = org.mockito.Mockito.mock(DepositRepository.class);
        AppUserRepository users = org.mockito.Mockito.mock(AppUserRepository.class);
        when(users.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));
        String txRef = "provider-conflict-ref";
        String key = "flutterwave:" + txRef;
        DepositEntity prior = new DepositEntity(user.getId(), 125_050L, "NGN",
                "FLUTTERWAVE", txRef, key, fingerprint(user.getId(), 125_050L, "NGN"), "SUCCESSFUL");
        when(deposits.findByUserIdAndIdempotencyKey(user.getId(), key)).thenReturn(Optional.of(prior));

        DepositService service = new DepositService(users, deposits,
                org.mockito.Mockito.mock(AllocationRuleRepository.class),
                org.mockito.Mockito.mock(AllocationRunRepository.class),
                org.mockito.Mockito.mock(AllocationEntryRepository.class),
                org.mockito.Mockito.mock(AllocationCalculator.class),
                org.mockito.Mockito.mock(AuditEventService.class),
                org.mockito.Mockito.mock(WalletService.class),
                org.mockito.Mockito.mock(NotificationService.class),
                org.mockito.Mockito.mock(SalaryCycleService.class));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.recordFlutterwaveDeposit(user.getEmail(), txRef, 200_000L));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    private String fingerprint(java.util.UUID userId, long amountMinor, String currency) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest((userId + ":" + amountMinor + ":" + currency).getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }
}
