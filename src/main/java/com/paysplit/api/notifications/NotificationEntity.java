package com.paysplit.api.notifications;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notification")
public class NotificationEntity {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(nullable = false, length = 40) private String type;
    @Column(nullable = false, length = 120) private String title;
    @Column(nullable = false, length = 300) private String body;
    @Column(name = "read_at") private Instant readAt;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected NotificationEntity() {}
    public NotificationEntity(UUID userId, String type, String title, String body) {
        this.id = UUID.randomUUID(); this.userId = userId; this.type = type;
        this.title = title; this.body = body; this.createdAt = Instant.now();
    }
    public void markRead() { if (readAt == null) readAt = Instant.now(); }
    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getType() { return type; }
    public String getTitle() { return title; }
    public String getBody() { return body; }
    public Instant getReadAt() { return readAt; }
    public Instant getCreatedAt() { return createdAt; }
}
