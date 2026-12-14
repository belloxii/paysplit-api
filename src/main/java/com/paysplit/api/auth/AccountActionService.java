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
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String EMAIL_VERIFICATION = "EMAIL_VERIFICATION";
    private static final String EMAIL_VERIFICATION_OTP = "EMAIL_VERIFICATION_OTP";
    private final AppUserRepository users;
    private final AccountActionTokenRepository tokens;
    private final EmailDeliveryService email;
    private final PasswordEncoder passwords;
    private final AuditEventService audit;
    private final String frontendUrl;

    public AccountActionService(AppUserRepository users, AccountActionTokenRepository tokens,
            EmailDeliveryService email, PasswordEncoder passwords, AuditEventService audit,
            @Value("${app.frontend-url:http://localhost:3000}") String frontendUrl) {
        this.users = users;
        this.tokens = tokens;
        this.email = email;
        this.passwords = passwords;
        this.audit = audit;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
    }

    @Transactional
    public void requestVerification(String address) {
        email.ensureConfigured();
        users.findByEmailIgnoreCase(address.trim().toLowerCase(Locale.ROOT)).ifPresent(user -> {
            if (!user.isEmailVerified()) issueVerificationOptions(user);
        });
    }

    private void issueVerificationOptions(AppUser user) {
        tokens.deleteByUserIdAndPurpose(user.getId(), EMAIL_VERIFICATION);
        tokens.deleteByUserIdAndPurpose(user.getId(), EMAIL_VERIFICATION_OTP);

        byte[] tokenBytes = new byte[32];
        RANDOM.nextBytes(tokenBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        tokens.save(new AccountActionTokenEntity(user.getId(), hash(rawToken), EMAIL_VERIFICATION,
                Instant.now().plus(24, ChronoUnit.HOURS)));

        String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
        tokens.save(new AccountActionTokenEntity(user.getId(), hash(code), EMAIL_VERIFICATION_OTP,
                Instant.now().plus(10, ChronoUnit.MINUTES)));

        String link = frontendUrl + "/verify-email?token=" + rawToken;
        String body = "Your PaySplit email verification code is:\n\n" + code
                + "\n\nThe code expires in 10 minutes and can only be used once."
                + "\n\nAlternatively, verify your email using this one-time magic link (valid for 24 hours):"
                + "\n\n" + link
                + "\n\nIf you did not create this account, you can ignore this email.";
        email.send(user.getEmail(), "Verify your PaySplit email", body);
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        AccountActionTokenEntity token = usable(rawToken, EMAIL_VERIFICATION);
        completeEmailVerification(token);
    }

    @Transactional
    public void verifyEmailOtp(String code) {
        if (code == null || !code.matches("\\d{6}")) throw invalidCode();
        AccountActionTokenEntity token = usable(code, EMAIL_VERIFICATION_OTP);
        completeEmailVerification(token);
    }

    private void completeEmailVerification(AccountActionTokenEntity token) {
        AppUser user = users.findById(token.getUserId()).orElseThrow(this::invalidLink);
        user.markEmailVerified();
        token.consume();
        tokens.deleteByUserIdAndPurpose(user.getId(), EMAIL_VERIFICATION);
        tokens.deleteByUserIdAndPurpose(user.getId(), EMAIL_VERIFICATION_OTP);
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
        AccountActionTokenEntity token = usable(rawToken, "PASSWORD_RESET");
        AppUser user = users.findById(token.getUserId()).orElseThrow(this::invalidLink);
        user.changePassword(passwords.encode(newPassword));
        token.consume();
        tokens.deleteByUserIdAndPurpose(user.getId(), "PASSWORD_RESET");
        audit.record(user.getId(), "USER", user.getId(), "PASSWORD_RESET", Map.of("allPreviousSessionsRevoked", true));
    }

    private void issue(AppUser user, String purpose, long hours, String route, String subject) {
        tokens.deleteByUserIdAndPurpose(user.getId(), purpose);
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokens.save(new AccountActionTokenEntity(user.getId(), hash(raw), purpose,
                Instant.now().plus(hours, ChronoUnit.HOURS)));
        String link = frontendUrl + route + "?token=" + raw;
        email.send(user.getEmail(), subject, "Use this one-time link to continue. It expires in " + hours
                + " hour(s):\n\n" + link + "\n\nIf you did not request this, you can ignore this email.");
    }

    private AccountActionTokenEntity usable(String raw, String purpose) {
        if (raw == null || raw.isBlank()) throw invalidLink();
        return tokens.findByTokenHash(hash(raw))
                .filter(value -> value.isUsable(purpose, Instant.now()))
                .orElseThrow(this::invalidLink);
    }

    private String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 is unavailable.", ex);
        }
    }

    private ResponseStatusException invalidLink() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "This verification link is invalid or has expired. Request a new one.");
    }

    private ResponseStatusException invalidCode() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "This verification code is invalid or has expired. Request a new code.");
    }
}