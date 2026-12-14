package com.paysplit.api.notifications;

import java.time.Instant;

public record NotificationPreferenceResponse(boolean inAppEnabled, boolean emailEnabled,
        boolean smsEnabled, Instant updatedAt) {
    public static NotificationPreferenceResponse from(NotificationPreferenceEntity entity) {
        return new NotificationPreferenceResponse(entity.isInAppEnabled(), entity.isEmailEnabled(),
                entity.isSmsEnabled(), entity.getUpdatedAt());
    }
}
