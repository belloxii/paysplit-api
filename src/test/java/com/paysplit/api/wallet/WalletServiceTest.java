package com.paysplit.api.wallet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.api.allocation.AllocationCalculator;
import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.deposits.AllocationEntryEntity;
import com.paysplit.api.deposits.AllocationRunEntity;
import com.paysplit.api.deposits.DepositEntity;
import com.paysplit.api.rules.AllocationRuleRepository;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.kyc.KycSessionEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.web.server.ResponseStatusException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WalletServiceTest {
    @Test
    void verifiedDepositCreditsAvailableAndPostsSavingsAllocationWithLedgerEntries() {
        var users = mock(AppUserRepository.class);
        var accounts = mock(WalletAccountRepository.class);
        var ledger = mock(WalletLedgerEntryRepository.class);
        var audit = mock(AuditEventService.class);
        var rules = mock(AllocationRuleRepository.class);
        var calculator = mock(AllocationCalculator.class);
        var manualRuns = mock(ManualAllocationRunRepository.class);
        var manualEntries = mock(ManualAllocationEntryRepository.class);
        when(accounts.findByUserIdAndName(any(), any())).thenReturn(Optional.empty());
        when(accounts.save(any())).thenAnswer(call -> call.getArgument(0));
        when(ledger.save(any())).thenAnswer(call -> call.getArgument(0));

        WalletService service = new WalletService(users, accounts, ledger, audit,
                rules, calculator, manualRuns, manualEntries);
        UUID userId = UUID.randomUUID();
        DepositEntity deposit = new DepositEntity(userId, 10_000, "NGN", "FLUTTERWAVE",
                "tx-ref-1", "flutterwave:tx-ref-1", "fingerprint", "SUCCESSFUL");
        AllocationRunEntity run = new AllocationRunEntity(deposit.getId(), userId, 3_000, 7_000, "PLANNED");
        AllocationEntryEntity allocation = new AllocationEntryEntity(run.getId(), UUID.randomUUID(),
                "Emergency savings", 3_000, "NGN", "PLANNED");

        service.postVerifiedDeposit(userId, deposit, run, List.of(allocation));

        ArgumentCaptor<WalletAccountEntity> accountCaptor = ArgumentCaptor.forClass(WalletAccountEntity.class);
        verify(accounts, times(2)).save(accountCaptor.capture());
        List<WalletAccountEntity> savedAccounts = accountCaptor.getAllValues();
        assertEquals("Available", savedAccounts.get(0).getName());
        assertEquals(7_000, savedAccounts.get(0).getBalanceMinor());
        assertEquals("Savings · Emergency savings", savedAccounts.get(1).getName());
        assertEquals(3_000, savedAccounts.get(1).getBalanceMinor());
        verify(ledger, times(3)).save(any(WalletLedgerEntryEntity.class));
        assertEquals("POSTED", run.getStatus());
        assertEquals("POSTED", allocation.getStatus());
    }
    @Test
    void verifiedDepositRingFencesBeneficiaryPayoutInPendingWallet() {
        var users = mock(AppUserRepository.class);
        var accounts = mock(WalletAccountRepository.class);
        var ledger = mock(WalletLedgerEntryRepository.class);
        var audit = mock(AuditEventService.class);
        var rules = mock(AllocationRuleRepository.class);
        var calculator = mock(AllocationCalculator.class);
        var manualRuns = mock(ManualAllocationRunRepository.class);
        var manualEntries = mock(ManualAllocationEntryRepository.class);
        when(accounts.findByUserIdAndName(any(), any())).thenReturn(Optional.empty());
        when(accounts.save(any())).thenAnswer(call -> call.getArgument(0));
        when(ledger.save(any())).thenAnswer(call -> call.getArgument(0));

        WalletService service = new WalletService(users, accounts, ledger, audit,
                rules, calculator, manualRuns, manualEntries);
        UUID userId = UUID.randomUUID();
        DepositEntity deposit = new DepositEntity(userId, 10_000, "NGN", "FLUTTERWAVE",
                "tx-ref-2", "flutterwave:tx-ref-2", "fingerprint", "SUCCESSFUL");
        AllocationRunEntity run = new AllocationRunEntity(deposit.getId(), userId, 4_000, 6_000, "PLANNED");
        AllocationEntryEntity payout = new AllocationEntryEntity(run.getId(), UUID.randomUUID(),
                "Family support", 4_000, "NGN", "BENEFICIARY", UUID.randomUUID().toString(), "PLANNED");

        service.postVerifiedDeposit(userId, deposit, run, List.of(payout));

        ArgumentCaptor<WalletAccountEntity> accountCaptor = ArgumentCaptor.forClass(WalletAccountEntity.class);
        verify(accounts, times(2)).save(accountCaptor.capture());
        List<WalletAccountEntity> saved = accountCaptor.getAllValues();
        assertEquals("Available", saved.get(0).getName());
        assertEquals(6_000, saved.get(0).getBalanceMinor());
        assertEquals("Pending payouts", saved.get(1).getName());
        assertEquals("PAYOUT_HOLD", saved.get(1).getType());
        assertEquals(4_000, saved.get(1).getBalanceMinor());
        verify(ledger, times(3)).save(any(WalletLedgerEntryEntity.class));
        assertEquals("PENDING_TRANSFERS", run.getStatus());
        assertEquals("PENDING_TRANSFER", payout.getStatus());
    }

    @Test
    void manualTransfersCannotSpendPendingPayoutWalletButDispatcherCan() {
        var users = mock(AppUserRepository.class);
        var accounts = mock(WalletAccountRepository.class);
        var ledger = mock(WalletLedgerEntryRepository.class);
        var audit = mock(AuditEventService.class);
        var rules = mock(AllocationRuleRepository.class);
        var calculator = mock(AllocationCalculator.class);
        var manualRuns = mock(ManualAllocationRunRepository.class);
        var manualEntries = mock(ManualAllocationEntryRepository.class);
        WalletService service = new WalletService(users, accounts, ledger, audit,
                rules, calculator, manualRuns, manualEntries);
        UUID userId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        WalletAccountEntity hold = new WalletAccountEntity(userId, "Pending payouts", "PAYOUT_HOLD");
        hold.credit(4_000);
        when(accounts.findByIdAndUserId(walletId, userId)).thenReturn(Optional.of(hold));
        when(ledger.save(any())).thenAnswer(call -> call.getArgument(0));

        assertThrows(ResponseStatusException.class,
                () -> service.reserveTransfer(userId, walletId, UUID.randomUUID(), 1_000, false));
        assertEquals(4_000, hold.getBalanceMinor());

        service.reserveTransfer(userId, walletId, UUID.randomUUID(), 1_000, true);
        assertEquals(3_000, hold.getBalanceMinor());
        verify(ledger).save(any(WalletLedgerEntryEntity.class));
    }



    @Test
    void manualAllocationQueuesBeneficiaryPayoutAndRingFencesFunds() {
        var users = mock(AppUserRepository.class);
        var accounts = mock(WalletAccountRepository.class);
        var ledger = mock(WalletLedgerEntryRepository.class);
        var audit = mock(AuditEventService.class);
        var rules = mock(AllocationRuleRepository.class);
        var calculator = mock(AllocationCalculator.class);
        var manualRuns = mock(ManualAllocationRunRepository.class);
        var manualEntries = mock(ManualAllocationEntryRepository.class);
        var allocationRuns = mock(com.paysplit.api.deposits.AllocationRunRepository.class);
        var allocationEntries = mock(com.paysplit.api.deposits.AllocationEntryRepository.class);
        var kycSessions = mock(KycSessionRepository.class);
        var approvedSession = mock(KycSessionEntity.class);

        var user = new com.paysplit.api.user.AppUser("manual-payout@example.test", "hash", "Test User");
        UUID userId = user.getId();
        var available = new WalletAccountEntity(userId, "Available", "AVAILABLE");
        available.credit(10_000);
        when(users.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));
        when(kycSessions.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(approvedSession));
        when(approvedSession.getStatus()).thenReturn("APPROVED");
        when(manualRuns.findByUserIdAndIdempotencyKey(userId, "manual-payout-1")).thenReturn(Optional.empty());
        when(manualRuns.save(any())).thenAnswer(call -> call.getArgument(0));
        when(accounts.findByUserIdAndName(userId, "Available")).thenReturn(Optional.of(available));
        when(accounts.findByUserIdAndName(userId, "Pending payouts")).thenReturn(Optional.empty());
        when(accounts.save(any())).thenAnswer(call -> call.getArgument(0));
        when(ledger.save(any())).thenAnswer(call -> call.getArgument(0));
        when(manualEntries.save(any())).thenAnswer(call -> call.getArgument(0));
        when(allocationRuns.save(any())).thenAnswer(call -> call.getArgument(0));
        when(allocationEntries.save(any())).thenAnswer(call -> call.getArgument(0));

        UUID ruleId = UUID.randomUUID();
        UUID beneficiaryId = UUID.randomUUID();
        when(calculator.preview(4_000, List.of())).thenReturn(new com.paysplit.api.allocation.AllocationPreview(
                4_000, 4_000, 0,
                List.of(new com.paysplit.api.allocation.AllocationLine(
                        ruleId.toString(), "Family support", 4_000, "BENEFICIARY", beneficiaryId.toString()))));

        WalletService service = new WalletService(users, accounts, ledger, audit, rules, calculator,
                manualRuns, manualEntries, allocationRuns, allocationEntries, kycSessions);
        ManualAllocationResponse response = service.executeManualAllocation(
                user.getEmail(), "manual-payout-1", new ManualAllocationRequest(4_000));

        assertEquals(6_000, available.getBalanceMinor());
        assertEquals("PENDING_TRANSFERS", response.status());
        assertEquals("PENDING_TRANSFER", response.entries().get(0).status());
        verify(allocationRuns).save(any(com.paysplit.api.deposits.AllocationRunEntity.class));
        verify(allocationEntries).save(any(com.paysplit.api.deposits.AllocationEntryEntity.class));
        verify(ledger, times(2)).save(any(WalletLedgerEntryEntity.class));
    }


    @Test
    void manualAllocationIsBlockedUntilLatestKycSessionIsApproved() {
        var users = mock(AppUserRepository.class);
        var accounts = mock(WalletAccountRepository.class);
        var ledger = mock(WalletLedgerEntryRepository.class);
        var audit = mock(AuditEventService.class);
        var rules = mock(AllocationRuleRepository.class);
        var calculator = mock(AllocationCalculator.class);
        var manualRuns = mock(ManualAllocationRunRepository.class);
        var manualEntries = mock(ManualAllocationEntryRepository.class);
        var allocationRuns = mock(com.paysplit.api.deposits.AllocationRunRepository.class);
        var allocationEntries = mock(com.paysplit.api.deposits.AllocationEntryRepository.class);
        var kycSessions = mock(KycSessionRepository.class);
        var user = new com.paysplit.api.user.AppUser("kyc-required@example.test", "hash", "KYC Required");
        when(users.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));
        when(kycSessions.findFirstByUserIdOrderByCreatedAtDesc(user.getId())).thenReturn(Optional.empty());

        WalletService service = new WalletService(users, accounts, ledger, audit, rules, calculator,
                manualRuns, manualEntries, allocationRuns, allocationEntries, kycSessions);

        var error = assertThrows(ResponseStatusException.class,
                () -> service.executeManualAllocation(user.getEmail(), "manual-before-kyc",
                        new ManualAllocationRequest(5_000)));

        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN, error.getStatusCode());
        verify(manualRuns, org.mockito.Mockito.never()).save(any());
        verify(accounts, org.mockito.Mockito.never()).findByUserIdAndName(any(), any());
    }


    @Test
    void failedPayoutRefundIsRecordedInTheDoubleEntryJournal() {
        var users = mock(AppUserRepository.class);
        var accounts = mock(WalletAccountRepository.class);
        var ledger = mock(WalletLedgerEntryRepository.class);
        var audit = mock(AuditEventService.class);
        var rules = mock(AllocationRuleRepository.class);
        var calculator = mock(AllocationCalculator.class);
        var manualRuns = mock(ManualAllocationRunRepository.class);
        var manualEntries = mock(ManualAllocationEntryRepository.class);
        var allocationRuns = mock(com.paysplit.api.deposits.AllocationRunRepository.class);
        var allocationEntries = mock(com.paysplit.api.deposits.AllocationEntryRepository.class);
        var kycSessions = mock(KycSessionRepository.class);
        var journal = mock(com.paysplit.api.ledger.WalletJournalService.class);
        UUID userId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        WalletAccountEntity wallet = new WalletAccountEntity(userId, "Available", "AVAILABLE");
        when(accounts.findByIdAndUserId(walletId, userId)).thenReturn(Optional.of(wallet));
        when(ledger.existsByIdempotencyKey("transfer:" + transferId + ":refund"))
                .thenReturn(false, true);
        when(ledger.save(any())).thenAnswer(call -> call.getArgument(0));

        WalletService service = new WalletService(users, accounts, ledger, audit, rules, calculator,
                manualRuns, manualEntries, allocationRuns, allocationEntries, kycSessions, journal);

        service.refundTransfer(userId, walletId, transferId, 2_500);
        service.refundTransfer(userId, walletId, transferId, 2_500);

        assertEquals(2_500, wallet.getBalanceMinor());
        verify(journal).refundTransfer(transferId, wallet, 2_500);
    }



    @Test
    void walletListUsesPostedJournalBalanceInsteadOfLegacyProjection() {
        var users = mock(AppUserRepository.class);
        var accounts = mock(WalletAccountRepository.class);
        var journal = mock(com.paysplit.api.ledger.WalletJournalService.class);
        var user = new com.paysplit.api.user.AppUser("ledger-balance@example.test", "hash", "Ledger Balance");
        WalletAccountEntity available = new WalletAccountEntity(user.getId(), "Available", "AVAILABLE");
        available.credit(12_000);
        when(users.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));
        when(accounts.findAllByUserIdOrderByCreatedAtAsc(user.getId())).thenReturn(List.of(available));
        when(journal.balanceMinor(available)).thenReturn(9_500L);

        WalletService service = new WalletService(users, accounts, mock(WalletLedgerEntryRepository.class),
                mock(AuditEventService.class), mock(AllocationRuleRepository.class),
                mock(AllocationCalculator.class), mock(ManualAllocationRunRepository.class),
                mock(ManualAllocationEntryRepository.class),
                mock(com.paysplit.api.deposits.AllocationRunRepository.class),
                mock(com.paysplit.api.deposits.AllocationEntryRepository.class),
                mock(KycSessionRepository.class), journal);

        List<WalletAccountResponse> response = service.list(user.getEmail());

        assertEquals(9_500L, response.get(0).balanceMinor());
        verify(journal).balanceMinor(available);
    }

    @Test
    void payoutCannotSpendMoreThanThePostedJournalBalance() {
        var accounts = mock(WalletAccountRepository.class);
        var journal = mock(com.paysplit.api.ledger.WalletJournalService.class);
        UUID userId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        WalletAccountEntity available = new WalletAccountEntity(userId, "Available", "AVAILABLE");
        available.credit(10_000);
        when(accounts.findByIdAndUserId(walletId, userId)).thenReturn(Optional.of(available));
        when(journal.balanceMinor(available)).thenReturn(5_000L);

        WalletService service = new WalletService(mock(AppUserRepository.class), accounts,
                mock(WalletLedgerEntryRepository.class), mock(AuditEventService.class),
                mock(AllocationRuleRepository.class), mock(AllocationCalculator.class),
                mock(ManualAllocationRunRepository.class), mock(ManualAllocationEntryRepository.class),
                mock(com.paysplit.api.deposits.AllocationRunRepository.class),
                mock(com.paysplit.api.deposits.AllocationEntryRepository.class),
                mock(KycSessionRepository.class), journal);

        assertThrows(ResponseStatusException.class,
                () -> service.reserveTransfer(userId, walletId, UUID.randomUUID(), 6_000));

        assertEquals(10_000L, available.getBalanceMinor());
        verify(journal).balanceMinor(available);
    }

}
