package com.paysplit.api.notifications;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notification_preference")
public class NotificationPreferenceEntity {
    @Id @Column(name = "user_id") private UUID userId;
    @Column(name = "in_app_enabled", nullable = false) private boolean inAppEnabled = true;
    @Column(name = "email_enabled", nullable = false) private boolean emailEnabled = true;
    @Column(name = "sms_enabled", nullable = false) private boolean smsEnabled;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    protected NotificationPreferenceEntity() {}
    public NotificationPreferenceEntity(UUID userId) {
        this.userId = userId; this.updatedAt = Instant.now();
    }
    public void update(boolean inAppEnabled, boolean emailEnabled, boolean smsEnabled) {
        this.inAppEnabled = inAppEnabled;
        this.emailEnabled = emailEnabled;
        this.smsEnabled = smsEnabled;
        this.updatedAt = Instant.now();
    }
    public UUID getUserId() { return userId; }
    public boolean isInAppEnabled() { return inAppEnabled; }
    public boolean isEmailEnabled() { return emailEnabled; }
    public boolean isSmsEnabled() { return smsEnabled; }
    public Instant getUpdatedAt() { return updatedAt; }
}
