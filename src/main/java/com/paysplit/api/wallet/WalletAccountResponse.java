package com.paysplit.api.wallet;

import java.time.Instant;
import java.util.UUID;

public record WalletAccountResponse(UUID id, String name, String type,
        String currency, long balanceMinor, Instant createdAt) {
    public static WalletAccountResponse from(WalletAccountEntity account) {
        return new WalletAccountResponse(account.getId(), account.getName(), account.getType(),
                account.getCurrency(), account.getBalanceMinor(), account.getCreatedAt());
    }
}
