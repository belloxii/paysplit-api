package com.paysplit.api.notifications;

import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(UUID id, String type, String title,
        String body, Instant readAt, Instant createdAt) {
    public static NotificationResponse from(NotificationEntity entity) {
        return new NotificationResponse(entity.getId(), entity.getType(),
                entity.getTitle(), entity.getBody(), entity.getReadAt(), entity.getCreatedAt());
    }
}
