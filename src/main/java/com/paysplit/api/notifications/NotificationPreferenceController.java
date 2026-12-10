package com.paysplit.api.notifications;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notification-preferences")
public class NotificationPreferenceController {
    private final NotificationPreferenceService preferences;
    public NotificationPreferenceController(NotificationPreferenceService preferences) {
        this.preferences = preferences;
    }
    @GetMapping
    public NotificationPreferenceResponse get(@AuthenticationPrincipal UserDetails principal) {
        return preferences.get(principal.getUsername());
    }
    @PutMapping
    public NotificationPreferenceResponse update(@AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody NotificationPreferenceRequest request) {
        return preferences.update(principal.getUsername(), request);
    }
}
