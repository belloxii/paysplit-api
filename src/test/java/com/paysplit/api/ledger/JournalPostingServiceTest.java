package com.paysplit.api.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class JournalPostingServiceTest {
    @Mock private JournalTransactionRepository journals;
    @Mock private JournalEntryRepository entries;
    @Mock private LedgerAccountRepository accounts;
    @InjectMocks private JournalPostingService service;

    @Test
    void rejectsUnbalancedPostingBeforeWritingAnything() {
        UUID debitAccount = UUID.randomUUID();
        UUID creditAccount = UUID.randomUUID();
        JournalPostingRequest request = new JournalPostingRequest(
                "deposit:123", "DEPOSIT", UUID.randomUUID(), "NGN", "Verified deposit",
                List.of(new JournalLine(debitAccount, "DEBIT", 10_000),
                        new JournalLine(creditAccount, "CREDIT", 9_999)));

        assertThrows(IllegalArgumentException.class, () -> service.post(request));
        verify(journals, never()).saveAndFlush(any());
        verify(entries, never()).saveAll(any());
    }

    @Test
    void rejectsPostingWithLessThanTwoLines() {
        JournalPostingRequest request = new JournalPostingRequest(
                "one-line", "TEST", UUID.randomUUID(), "NGN", "Invalid",
                List.of(new JournalLine(UUID.randomUUID(), "DEBIT", 100)));

        assertThrows(IllegalArgumentException.class, () -> service.post(request));
        verify(journals, never()).saveAndFlush(any());
    }

    @Test
    void createsAndPostsBalancedJournal() {
        UUID debitAccount = UUID.randomUUID();
        UUID creditAccount = UUID.randomUUID();
        LedgerAccountEntity debit = org.mockito.Mockito.mock(LedgerAccountEntity.class);
        LedgerAccountEntity credit = org.mockito.Mockito.mock(LedgerAccountEntity.class);
        when(debit.getCurrency()).thenReturn("NGN");
        when(credit.getCurrency()).thenReturn("NGN");
        when(accounts.findById(debitAccount)).thenReturn(Optional.of(debit));
        when(accounts.findById(creditAccount)).thenReturn(Optional.of(credit));
        when(journals.saveAndFlush(any(JournalTransactionEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(journals.save(any(JournalTransactionEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(entries.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));

        JournalTransactionEntity result = service.post(new JournalPostingRequest(
                "deposit:456", "DEPOSIT", UUID.randomUUID(), "NGN", "Verified deposit",
                List.of(new JournalLine(debitAccount, "DEBIT", 12_500),
                        new JournalLine(creditAccount, "CREDIT", 12_500))));

        assertEquals("POSTED", result.getStatus());
        assertEquals("deposit:456", result.getIdempotencyKey());
        verify(entries).saveAll(any());
        verify(journals).save(result);
    }

    @Test
    void returnsExistingJournalForSameIdempotentPayload() {
        JournalPostingRequest request = new JournalPostingRequest(
                "existing-key", "DEPOSIT", UUID.randomUUID(), "NGN", "Verified deposit",
                List.of(new JournalLine(UUID.randomUUID(), "DEBIT", 5_000),
                        new JournalLine(UUID.randomUUID(), "CREDIT", 5_000)));
        // Fingerprinting includes the reference and lines, so construct the existing journal
        // through the same public domain constructor using a deterministic equivalent hash.
        String fingerprint = fingerprint(request);
        JournalTransactionEntity prior = new JournalTransactionEntity(
                "existing-key", fingerprint, request.referenceType(), request.referenceId(),
                request.currency(), request.description());
        prior.markPosted();
        when(journals.findByIdempotencyKey("existing-key")).thenReturn(Optional.of(prior));

        assertEquals(prior, service.post(request));
        verify(journals, never()).saveAndFlush(any());
    }

    @Test
    void rejectsReuseOfIdempotencyKeyWithDifferentPayload() {
        UUID referenceId = UUID.randomUUID();
        JournalTransactionEntity prior = new JournalTransactionEntity(
                "reused-key", "different-fingerprint", "DEPOSIT", referenceId,
                "NGN", "Original deposit");
        prior.markPosted();
        when(journals.findByIdempotencyKey("reused-key")).thenReturn(Optional.of(prior));

        JournalPostingRequest changed = new JournalPostingRequest(
                "reused-key", "DEPOSIT", referenceId, "NGN", "Changed amount",
                List.of(new JournalLine(UUID.randomUUID(), "DEBIT", 7_000),
                        new JournalLine(UUID.randomUUID(), "CREDIT", 7_000)));

        assertThrows(IllegalStateException.class, () -> service.post(changed));
        verify(journals, never()).saveAndFlush(any());
        verify(entries, never()).saveAll(any());
    }

    @Test
    void rejectsJournalAccountCurrencyMismatchBeforeCreatingHeader() {
        UUID debitAccount = UUID.randomUUID();
        UUID creditAccount = UUID.randomUUID();
        LedgerAccountEntity debit = org.mockito.Mockito.mock(LedgerAccountEntity.class);
        LedgerAccountEntity credit = org.mockito.Mockito.mock(LedgerAccountEntity.class);
        when(debit.getCurrency()).thenReturn("NGN");
        when(credit.getCurrency()).thenReturn("USD");
        when(accounts.findById(debitAccount)).thenReturn(Optional.of(debit));
        when(accounts.findById(creditAccount)).thenReturn(Optional.of(credit));

        JournalPostingRequest request = new JournalPostingRequest(
                "currency-mismatch", "DEPOSIT", UUID.randomUUID(), "NGN", "Mixed currency",
                List.of(new JournalLine(debitAccount, "DEBIT", 1_000),
                        new JournalLine(creditAccount, "CREDIT", 1_000)));

        assertThrows(IllegalArgumentException.class, () -> service.post(request));
        verify(journals, never()).saveAndFlush(any());
    }

    private String fingerprint(JournalPostingRequest request) {
        try {
            String canonical = request.referenceType().trim() + "|" + request.referenceId() + "|"
                    + request.currency() + "|" + request.description().trim() + "|"
                    + request.lines().stream().map(line -> line.ledgerAccountId() + ":"
                            + line.side().trim().toUpperCase() + ":" + line.amountMinor()).sorted().toList();
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}