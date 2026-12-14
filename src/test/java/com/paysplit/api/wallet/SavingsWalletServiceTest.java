package com.paysplit.api.wallet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.ledger.WalletJournalService;
import com.paysplit.api.rules.AllocationRuleRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class SavingsWalletServiceTest {
    @Mock private AppUserRepository users;
    @Mock private WalletAccountRepository accounts;
    @Mock private SavingsWalletMetadataRepository metadata;
    @Mock private AllocationRuleRepository rules;
    @Mock private AuditEventService audit;
    @Mock private WalletLedgerEntryRepository ledger;
    @Mock private WalletJournalService journal;

    @Test
    void savingsWalletListReturnsJournalBalanceInsteadOfLegacyProjection() {
        AppUser user = new AppUser("savings@example.test", "hash", "Savings User");
        WalletAccountEntity wallet = new WalletAccountEntity(user.getId(), "Emergency", "SAVINGS");
        wallet.credit(300L);
        SavingsWalletMetadataEntity item = new SavingsWalletMetadataEntity(
                wallet.getId(), user.getId(), "EMERGENCY", 10_000L, "Emergency fund");
        when(users.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));
        when(metadata.findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(user.getId()))
                .thenReturn(List.of(item));
        when(accounts.findByIdAndUserId(wallet.getId(), user.getId())).thenReturn(Optional.of(wallet));
        when(journal.balanceMinor(wallet)).thenReturn(800L);

        SavingsWalletService service = new SavingsWalletService(
                users, accounts, metadata, rules, audit, ledger, journal);

        SavingsWalletResponse response = service.list(user.getEmail()).get(0);

        assertEquals(800L, response.balanceMinor());
        verify(journal).balanceMinor(wallet);
    }

    @Test
    void archiveRejectsWalletWithJournalBalanceEvenWhenLegacyProjectionIsZero() {
        AppUser user = new AppUser("savings@example.test", "hash", "Savings User");
        WalletAccountEntity wallet = new WalletAccountEntity(user.getId(), "Emergency", "SAVINGS");
        SavingsWalletMetadataEntity item = new SavingsWalletMetadataEntity(
                wallet.getId(), user.getId(), "EMERGENCY", 10_000L, "Emergency fund");
        when(users.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));
        when(metadata.findByWalletAccountIdAndUserIdAndArchivedFalse(wallet.getId(), user.getId()))
                .thenReturn(Optional.of(item));
        when(accounts.findByIdAndUserId(wallet.getId(), user.getId())).thenReturn(Optional.of(wallet));
        when(journal.balanceMinor(wallet)).thenReturn(1L);

        SavingsWalletService service = new SavingsWalletService(
                users, accounts, metadata, rules, audit, ledger, journal);

        assertThrows(ResponseStatusException.class, () -> service.archive(user.getEmail(), wallet.getId()));
    }
}
