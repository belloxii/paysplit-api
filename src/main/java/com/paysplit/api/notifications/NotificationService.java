package com.paysplit.api.notifications;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.paysplit.api.user.AppUserRepository;

@Service
public class NotificationService {
    private final NotificationRepository notifications;
    private final AppUserRepository users;
    public NotificationService(NotificationRepository notifications, AppUserRepository users) {
        this.notifications = notifications; this.users = users;
    }

    @Transactional
    public void create(UUID userId, String type, String title, String body) {
        notifications.save(new NotificationEntity(userId, type, title, body));
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> list(String email) {
        UUID userId = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)).getId();
        return notifications.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(NotificationResponse::from).toList();
    }

    @Transactional
    public NotificationResponse markRead(String email, UUID notificationId) {
        UUID userId = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)).getId();
        NotificationEntity notification = notifications.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        notification.markRead();
        return NotificationResponse.from(notification);
    }
}
