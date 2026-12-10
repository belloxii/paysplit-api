package com.paysplit.api.auth;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountActionService {
    private static final SecureRandom RANDOM=new SecureRandom();
    private final AppUserRepository users;
    private final AccountActionTokenRepository tokens;
    private final EmailDeliveryService email;
    private final PasswordEncoder passwords;
    private final AuditEventService audit;
    private final String frontendUrl;

    public AccountActionService(AppUserRepository users, AccountActionTokenRepository tokens,
            EmailDeliveryService email, PasswordEncoder passwords, AuditEventService audit,
            @Value("${app.frontend-url:http://localhost:3000}") String frontendUrl) {
        this.users=users; this.tokens=tokens; this.email=email; this.passwords=passwords;
        this.audit=audit; this.frontendUrl=frontendUrl.replaceAll("/+$", "");
    }

    @Transactional
    public void requestVerification(String address) {
        email.ensureConfigured();
        users.findByEmailIgnoreCase(address.trim().toLowerCase(Locale.ROOT)).ifPresent(user -> {
            if (!user.isEmailVerified()) issue(user, "EMAIL_VERIFICATION", 24, "/verify-email", "Verify your PaySplit email");
        });
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        AccountActionTokenEntity token=usable(rawToken, "EMAIL_VERIFICATION");
        AppUser user=users.findById(token.getUserId()).orElseThrow(() -> invalid());
        user.markEmailVerified(); token.consume();
        audit.record(user.getId(), "USER", user.getId(), "EMAIL_VERIFIED", Map.of());
    }

    @Transactional
    public void requestPasswordReset(String address) {
        email.ensureConfigured();
        users.findByEmailIgnoreCase(address.trim().toLowerCase(Locale.ROOT))
            .ifPresent(user -> issue(user, "PASSWORD_RESET", 1, "/reset-password", "Reset your PaySplit password"));
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        AccountActionTokenEntity token=usable(rawToken, "PASSWORD_RESET");
        AppUser user=users.findById(token.getUserId()).orElseThrow(() -> invalid());
        user.changePassword(passwords.encode(newPassword));
        token.consume();
        tokens.deleteByUserIdAndPurpose(user.getId(), "PASSWORD_RESET");
        audit.record(user.getId(), "USER", user.getId(), "PASSWORD_RESET", Map.of("allPreviousSessionsRevoked", true));
    }

    private void issue(AppUser user, String purpose, long hours, String route, String subject) {
        tokens.deleteByUserIdAndPurpose(user.getId(), purpose);
        byte[] bytes=new byte[32]; RANDOM.nextBytes(bytes);
        String raw=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokens.save(new AccountActionTokenEntity(user.getId(), hash(raw), purpose, Instant.now().plus(hours, ChronoUnit.HOURS)));
        String link=frontendUrl + route + "?token=" + raw;
        email.send(user.getEmail(), subject, "Use this one-time link to continue. It expires in " + hours +
                " hour(s):\n\n" + link + "\n\nIf you did not request this, you can ignore this email.");
    }

    private AccountActionTokenEntity usable(String raw, String purpose) {
        if (raw == null || raw.isBlank()) throw invalid();
        AccountActionTokenEntity token=tokens.findByTokenHash(hash(raw))
                .filter(value -> value.isUsable(purpose, Instant.now())).orElseThrow(() -> invalid());
        return token;
    }
    private String hash(String raw) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception ex) { throw new IllegalStateException("SHA-256 is unavailable.", ex); }
    }
    private ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "This link is invalid or has expired. Request a new one.");
    }
}