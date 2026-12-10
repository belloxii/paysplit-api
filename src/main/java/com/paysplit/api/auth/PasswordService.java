package com.paysplit.api.auth;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PasswordService {
    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final AuditEventService audit;
    public PasswordService(AppUserRepository users, PasswordEncoder encoder, AuditEventService audit) {
        this.users = users; this.encoder = encoder; this.audit = audit;
    }
    @Transactional
    public void change(String email, ChangePasswordRequest request) {
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!encoder.matches(request.currentPassword(), user.getPasswordHash()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Current password is incorrect.");
        if (encoder.matches(request.newPassword(), user.getPasswordHash()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a password you have not used before.");
        user.changePassword(encoder.encode(request.newPassword()));
        audit.record(user.getId(), "USER", user.getId(), "PASSWORD_CHANGED",
                Map.of("allPreviousSessionsRevoked", true));
    }
}
