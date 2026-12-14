package com.paysplit.api.ledger;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JournalPostingService {
    private final JournalTransactionRepository journals;
    private final JournalEntryRepository entries;
    private final LedgerAccountRepository accounts;

    public JournalPostingService(JournalTransactionRepository journals,
            JournalEntryRepository entries, LedgerAccountRepository accounts) {
        this.journals = journals;
        this.entries = entries;
        this.accounts = accounts;
    }

    @Transactional
    public JournalTransactionEntity post(JournalPostingRequest request) {
        validate(request);
        String key = request.idempotencyKey().trim();
        String fingerprint = fingerprint(request);
        var existing = journals.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            JournalTransactionEntity prior = existing.get();
            if (!prior.getPayloadFingerprint().equals(fingerprint)) {
                throw new IllegalStateException("Journal idempotency key was reused with a different posting.");
            }
            return prior;
        }

        List<LedgerAccountEntity> ledgerAccounts = request.lines().stream()
                .map(line -> accounts.findById(line.ledgerAccountId())
                        .orElseThrow(() -> new IllegalArgumentException("Ledger account does not exist: " + line.ledgerAccountId())))
                .toList();
        if (ledgerAccounts.stream().anyMatch(account -> !request.currency().equals(account.getCurrency()))) {
            throw new IllegalArgumentException("All journal accounts must use the journal currency.");
        }

        JournalTransactionEntity journal = journals.saveAndFlush(new JournalTransactionEntity(
                key, fingerprint, request.referenceType().trim(), request.referenceId(),
                request.currency(), request.description().trim()));
        List<JournalEntryEntity> lines = request.lines().stream()
                .map(line -> new JournalEntryEntity(journal.getId(), line.ledgerAccountId(),
                        line.side().trim().toUpperCase(), line.amountMinor(), request.currency()))
                .toList();
        entries.saveAll(lines);
        journal.markPosted();
        return journals.save(journal);
    }

    private void validate(JournalPostingRequest request) {
        if (request == null || request.idempotencyKey() == null || request.idempotencyKey().isBlank()
                || request.idempotencyKey().length() > 180
                || request.referenceType() == null || request.referenceType().isBlank()
                || request.referenceType().length() > 40
                || request.currency() == null || !request.currency().matches("[A-Z]{3}")
                || request.description() == null || request.description().isBlank()
                || request.description().length() > 240
                || request.lines() == null || request.lines().size() < 2) {
            throw new IllegalArgumentException("A journal requires a key, reference, currency, description and at least two lines.");
        }
        long debits = 0;
        long credits = 0;
        for (JournalLine line : request.lines()) {
            if (line == null || line.ledgerAccountId() == null || line.amountMinor() <= 0
                    || line.side() == null
                    || !(line.side().equalsIgnoreCase("DEBIT") || line.side().equalsIgnoreCase("CREDIT"))) {
                throw new IllegalArgumentException("Journal lines require an account, positive amount and DEBIT or CREDIT side.");
            }
            if (line.side().equalsIgnoreCase("DEBIT")) debits = Math.addExact(debits, line.amountMinor());
            else credits = Math.addExact(credits, line.amountMinor());
        }
        if (debits != credits) throw new IllegalArgumentException("Journal debits must equal credits.");
    }

    private String fingerprint(JournalPostingRequest request) {
        String canonical = request.referenceType().trim() + "|" + request.referenceId() + "|"
                + request.currency() + "|" + request.description().trim() + "|"
                + request.lines().stream().map(line -> line.ledgerAccountId() + ":"
                        + line.side().trim().toUpperCase() + ":" + line.amountMinor()).sorted().toList();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }
}
