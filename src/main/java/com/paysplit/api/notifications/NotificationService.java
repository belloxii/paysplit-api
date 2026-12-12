package com.paysplit.api.notifications;

import com.paysplit.api.auth.EmailDeliveryService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private final NotificationRepository notifications;
    private final NotificationPreferenceRepository preferences;
    private final AppUserRepository users;
    private final EmailDeliveryService email;

    public NotificationService(NotificationRepository notifications,
            NotificationPreferenceRepository preferences, AppUserRepository users,
            EmailDeliveryService email) {
        this.notifications = notifications;
        this.preferences = preferences;
        this.users = users;
        this.email = email;
    }

    @Transactional
    public void create(UUID userId, String type, String title, String body) {
        NotificationPreferenceEntity preference = preferences.findById(userId).orElse(null);
        boolean inAppEnabled = preference == null || preference.isInAppEnabled();
        boolean emailEnabled = preference != null && preference.isEmailEnabled();
        if (inAppEnabled) notifications.save(new NotificationEntity(userId, type, title, body));
        if (!emailEnabled) return;

        AppUser user = users.findById(userId).orElse(null);
        if (user == null) return;
        try {
            email.send(user.getEmail(), title, body);
        } catch (RuntimeException deliveryFailure) {
            // A mail relay outage must never roll back a verified payment, ledger
            // movement or in-app notification. The event remains visible in-app.
            log.warn("PaySplit notification email delivery failed; in-app notification was retained.");
        }
    }


    @Transactional
    public void createTransactional(UUID userId, String type, String title, String body) {
        notifications.save(new NotificationEntity(userId, type, title, body));
        AppUser user = users.findById(userId).orElse(null);
        if (user == null) return;
        try {
            email.send(user.getEmail(), title, body);
        } catch (RuntimeException deliveryFailure) {
            log.warn("PaySplit transactional email delivery failed; in-app notification was retained.");
        }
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
