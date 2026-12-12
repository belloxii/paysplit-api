package com.paysplit.api.beneficiaries;

import java.time.Instant;
import java.util.UUID;

public record BeneficiaryResponse(UUID id, String providerId, String bankCode,
        String bankName, String accountName, String maskedAccountNumber, String category,
        String narration, boolean archived, Instant createdAt) {
    public static BeneficiaryResponse from(BeneficiaryEntity entity, String masked) {
        return new BeneficiaryResponse(entity.getId(), entity.getProviderId(),
                entity.getBankCode(), entity.getBankName(), entity.getAccountName(),
                masked, entity.getCategory(), entity.getNarration(), entity.isArchived(), entity.getCreatedAt());
    }
}
