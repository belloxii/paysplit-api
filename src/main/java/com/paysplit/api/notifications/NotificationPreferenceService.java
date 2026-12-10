package com.paysplit.api.notifications;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class NotificationPreferenceService {
    private final AppUserRepository users;
    private final NotificationPreferenceRepository preferences;
    private final AuditEventService audit;
    public NotificationPreferenceService(AppUserRepository users,
            NotificationPreferenceRepository preferences, AuditEventService audit) {
        this.users = users; this.preferences = preferences; this.audit = audit;
    }
    @Transactional
    public NotificationPreferenceResponse get(String email) {
        AppUser user = requireUser(email);
        NotificationPreferenceEntity preference = preferences.findById(user.getId())
                .orElseGet(() -> preferences.save(new NotificationPreferenceEntity(user.getId())));
        return NotificationPreferenceResponse.from(preference);
    }
    @Transactional
    public NotificationPreferenceResponse update(String email, NotificationPreferenceRequest request) {
        AppUser user = requireUser(email);
        NotificationPreferenceEntity preference = preferences.findById(user.getId())
                .orElseGet(() -> new NotificationPreferenceEntity(user.getId()));
        preference.update(request.inAppEnabled(), request.emailEnabled(), request.smsEnabled());
        NotificationPreferenceEntity saved = preferences.save(preference);
        audit.record(user.getId(), "NOTIFICATION_PREFERENCE", user.getId(), "PREFERENCES_UPDATED",
                Map.of("inAppEnabled", request.inAppEnabled(),
                        "emailEnabled", request.emailEnabled(), "smsEnabled", request.smsEnabled()));
        return NotificationPreferenceResponse.from(saved);
    }
    private AppUser requireUser(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
}
