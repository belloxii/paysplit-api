package com.paysplit.api.payments;

import java.time.Instant;
import java.util.UUID;

public record VirtualAccountResponse(
        UUID id, String txRef, long amountMinor, String currency,
        String accountType, String accountNumber, String bankName, String status,
        String expiryDate, String note, Instant createdAt) {
    public static VirtualAccountResponse from(VirtualAccountEntity account) {
        return new VirtualAccountResponse(account.getId(), account.getTxRef(),
                account.getAmountMinor(), account.getCurrency(), account.getAccountType(),
                account.getAccountNumber(), account.getBankName(), account.getStatus(),
                account.getExpiryDate(), account.getNote(), account.getCreatedAt());
    }
}
