package com.paysplit.api.wallet;

import java.time.Instant;
import java.util.UUID;

public record SavingsWalletResponse(
        UUID id, String name, String category, String currency,
        long balanceMinor, Long targetMinor, String description,
        boolean archived, Instant createdAt, Instant updatedAt
) {
    public static SavingsWalletResponse from(WalletAccountEntity account, SavingsWalletMetadataEntity metadata) {
        return new SavingsWalletResponse(account.getId(), account.getName(), metadata.getCategory(),
                account.getCurrency(), account.getBalanceMinor(), metadata.getTargetMinor(),
                metadata.getDescription(), metadata.isArchived(), metadata.getCreatedAt(), metadata.getUpdatedAt());
    }
}
