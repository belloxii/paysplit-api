package com.paysplit.api.wallet;

import java.time.Instant;
import java.util.UUID;

public record WalletActivityResponse(
        UUID id,
        String entryType,
        long amountMinor,
        String currency,
        String referenceType,
        UUID referenceId,
        String description,
        Instant createdAt) {
    public static WalletActivityResponse from(WalletLedgerEntryEntity entry) {
        return new WalletActivityResponse(entry.getId(), entry.getEntryType(), entry.getAmountMinor(),
                entry.getCurrency(), entry.getReferenceType(), entry.getReferenceId(),
                entry.getDescription(), entry.getCreatedAt());
    }
}
