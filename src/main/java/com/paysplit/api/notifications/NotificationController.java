package com.paysplit.api.notifications;

import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final NotificationService notifications;
    public NotificationController(NotificationService notifications) { this.notifications = notifications; }
    @GetMapping
    public List<NotificationResponse> list(@AuthenticationPrincipal UserDetails principal) {
        return notifications.list(principal.getUsername());
    }
    @PostMapping("/{id}/read")
    public NotificationResponse markRead(@AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID id) {
        return notifications.markRead(principal.getUsername(), id);
    }
}
