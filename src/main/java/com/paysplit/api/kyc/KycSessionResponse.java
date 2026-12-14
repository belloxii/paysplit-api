package com.paysplit.api.kyc;

import java.time.Instant;
import java.util.UUID;

public record KycSessionResponse(
        UUID id, String referenceId, String status, Instant createdAt,
        String widgetId, String appId, String publicKey, boolean identityCaptured, String identityType) {
    public static KycSessionResponse from(KycSessionEntity entity,
            String widgetId, String appId, String publicKey) {
        return new KycSessionResponse(entity.getId(), entity.getReferenceId(),
                entity.getStatus(), entity.getCreatedAt(), widgetId, appId, publicKey,
                entity.isIdentityCaptured(), entity.getCapturedIdentityType());
    }
}
