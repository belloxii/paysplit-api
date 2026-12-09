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

}
