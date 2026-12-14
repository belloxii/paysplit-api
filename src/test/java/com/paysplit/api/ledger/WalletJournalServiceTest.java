package com.paysplit.api.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.api.deposits.DepositEntity;
import com.paysplit.api.wallet.WalletAccountEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WalletJournalServiceTest {
    @Mock private LedgerAccountRepository accounts;
    @Mock private JournalEntryRepository entries;
    @Mock private JournalPostingService postings;
    private WalletJournalService service;

    @BeforeEach
    void setUp() {
        service = new WalletJournalService(accounts, entries, postings);
    }

    @Test
    void verifiedFlutterwaveDepositDebitsCollectionAssetAndCreditsWalletLiability() {
        UUID clearingId = UUID.randomUUID();
        UUID walletLedgerId = UUID.randomUUID();
        WalletAccountEntity wallet = new WalletAccountEntity(UUID.randomUUID(), "Available", "AVAILABLE");
        LedgerAccountEntity clearing = ledgerAccount(clearingId, "ASSET:FLUTTERWAVE_COLLECTION_CLEARING");
        when(accounts.findByAccountCodeAndCurrency("ASSET:FLUTTERWAVE_COLLECTION_CLEARING:NGN", "NGN"))
                .thenReturn(Optional.of(clearing));
        when(accounts.findByWalletAccountId(wallet.getId())).thenReturn(Optional.empty());
        when(accounts.save(any(LedgerAccountEntity.class))).thenAnswer(call -> {
            LedgerAccountEntity created = call.getArgument(0);
            assertEquals(wallet.getId(), created.getWalletAccountId());
            return ledgerAccount(walletLedgerId, created.getAccountCode());
        });
        DepositEntity deposit = new DepositEntity(wallet.getUserId(), 25_000, "NGN",
                "FLUTTERWAVE", "provider-ref", "deposit-key", "fingerprint", "SUCCESSFUL");

        service.postDeposit(deposit, wallet);

        ArgumentCaptor<JournalPostingRequest> captor = ArgumentCaptor.forClass(JournalPostingRequest.class);
        verify(postings).post(captor.capture());
        JournalPostingRequest posting = captor.getValue();
        assertEquals("deposit:" + deposit.getId() + ":journal", posting.idempotencyKey());
        assertEquals(25_000, posting.lines().get(0).amountMinor());
        assertEquals("DEBIT", posting.lines().get(0).side());
        assertEquals(clearingId, posting.lines().get(0).ledgerAccountId());
        assertEquals("CREDIT", posting.lines().get(1).side());
        assertEquals(walletLedgerId, posting.lines().get(1).ledgerAccountId());
    }

    @Test
    void payoutReservationSettlementAndFailureRefundEachCreateBalancedJournalRequests() {
        UUID walletId = UUID.randomUUID();
        UUID walletLedgerId = UUID.randomUUID();
        UUID payableId = UUID.randomUUID();
        UUID payoutClearingId = UUID.randomUUID();
        WalletAccountEntity wallet = new WalletAccountEntity(UUID.randomUUID(), "Available", "AVAILABLE");
        when(accounts.findByWalletAccountId(wallet.getId())).thenReturn(Optional.of(ledgerAccount(walletLedgerId, "WALLET")));
        when(accounts.findByAccountCodeAndCurrency("LIABILITY:FLUTTERWAVE_PAYOUTS_PAYABLE:NGN", "NGN"))
                .thenReturn(Optional.of(ledgerAccount(payableId, "PAYABLE")));
        when(accounts.findByAccountCodeAndCurrency("ASSET:FLUTTERWAVE_PAYOUT_CLEARING", "NGN"))
                .thenReturn(Optional.of(ledgerAccount(payoutClearingId, "PAYOUT_CLEARING")));
        UUID transferId = UUID.randomUUID();

        service.reserveTransfer(transferId, wallet, 9_500);
        service.settleTransfer(transferId, 9_500);
        service.refundTransfer(transferId, wallet, 9_500);

        ArgumentCaptor<JournalPostingRequest> captor = ArgumentCaptor.forClass(JournalPostingRequest.class);
        verify(postings, org.mockito.Mockito.times(3)).post(captor.capture());
        List<JournalPostingRequest> requests = captor.getAllValues();
        assertEquals("transfer:" + transferId + ":reserve", requests.get(0).idempotencyKey());
        assertEquals(walletLedgerId, requests.get(0).lines().get(0).ledgerAccountId());
        assertEquals(payableId, requests.get(0).lines().get(1).ledgerAccountId());
        assertEquals("DEBIT", requests.get(1).lines().get(0).side());
        assertEquals(payableId, requests.get(1).lines().get(0).ledgerAccountId());
        assertEquals(payoutClearingId, requests.get(1).lines().get(1).ledgerAccountId());
        assertEquals(payableId, requests.get(2).lines().get(0).ledgerAccountId());
        assertEquals(walletLedgerId, requests.get(2).lines().get(1).ledgerAccountId());
        requests.forEach(request -> assertEquals(
                request.lines().get(0).amountMinor(), request.lines().get(1).amountMinor()));
    }

    @Test
    void balanceIsCalculatedFromPostedJournalEntries() {
        UUID walletId = UUID.randomUUID();
        WalletAccountEntity wallet = new WalletAccountEntity(UUID.randomUUID(), "Available", "AVAILABLE");
        when(accounts.findByWalletAccountId(wallet.getId())).thenReturn(Optional.of(
                ledgerAccount(UUID.randomUUID(), "WALLET")));
        when(entries.calculateWalletLiabilityBalance(wallet.getId(), "NGN")).thenReturn(41_200L);

        assertEquals(41_200L, service.balanceMinor(wallet));
        verify(entries).calculateWalletLiabilityBalance(wallet.getId(), "NGN");
    }

    @Test
    void newEmptySavingsWalletWithoutJournalMappingHasZeroBalance() {
        WalletAccountEntity wallet = new WalletAccountEntity(UUID.randomUUID(), "Emergency savings", "SAVINGS");
        when(accounts.findByWalletAccountId(wallet.getId())).thenReturn(Optional.empty());

        assertEquals(0L, service.balanceMinor(wallet));
        org.mockito.Mockito.verifyNoInteractions(entries);
    }

    @Test
    void nonZeroWalletWithoutJournalMappingFailsClosed() {
        WalletAccountEntity wallet = new WalletAccountEntity(UUID.randomUUID(), "Legacy savings", "SAVINGS");
        wallet.credit(500L);
        when(accounts.findByWalletAccountId(wallet.getId())).thenReturn(Optional.empty());

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> service.balanceMinor(wallet));
        org.mockito.Mockito.verifyNoInteractions(entries);
    }

    private LedgerAccountEntity ledgerAccount(UUID id, String code) {
        return new LedgerAccountEntity(id, code, code, "LIABILITY", "NGN", null, false);
    }
}
