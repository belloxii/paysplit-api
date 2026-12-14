package com.paysplit.api.transfers;

import java.time.Instant;
import java.util.UUID;

public record TransferResponse(UUID id, UUID beneficiaryId, UUID walletAccountId,
        long amountMinor, String currency, String reference, String status,
        String providerTransferId, String narration, Instant createdAt) {
    public static TransferResponse from(TransferEntity transfer) {
        return new TransferResponse(transfer.getId(), transfer.getBeneficiaryId(),
                transfer.getWalletAccountId(), transfer.getAmountMinor(), transfer.getCurrency(),
                transfer.getReference(), transfer.getStatus(), transfer.getProviderTransferId(),
                transfer.getNarration(), transfer.getCreatedAt());
    }
}
