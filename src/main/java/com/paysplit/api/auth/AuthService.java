package com.paysplit.api.auth;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.security.JwtService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final AuditEventService auditEvents;
    private final AccountActionService accountActions;
    private final EmailDeliveryService emailDelivery;

    public AuthService(
            AppUserRepository users,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtService jwtService,
            AuditEventService auditEvents,
            AccountActionService accountActions,
            EmailDeliveryService emailDelivery) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.auditEvents = auditEvents;
        this.accountActions = accountActions;
        this.emailDelivery = emailDelivery;
    }

    @Transactional
    public RegistrationResponse register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        AppUser existing = users.findByEmailIgnoreCase(email).orElse(null);
        if (existing != null) {
            if (!existing.isEmailVerified()) {
                // An abandoned OTP flow can be resumed without creating a duplicate account.
                accountActions.requestVerification(existing.getEmail());
                return new RegistrationResponse(
                        "This account has not been verified yet. We sent a new verification code and link to your email.");
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "An account with this email already exists. Sign in or reset your password instead.");
        }

        AppUser saved = users.save(new AppUser(
                email,
                passwordEncoder.encode(request.password()),
                request.fullName().trim()
        ));
        // SMTP configuration is checked before the transaction commits. A signup
        // must not appear successful when PaySplit cannot issue its verification email.
        accountActions.requestVerification(saved.getEmail());
        auditEvents.record(saved.getId(), "USER", saved.getId(), "USER_REGISTERED",
                Map.of("email", saved.getEmail(), "emailVerified", false));
        return new RegistrationResponse("Account created. Check your email for a six-digit verification code or use the alternative magic link.");
    }

    public AuthResponse login(LoginRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        org.springframework.security.core.Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, request.password()));
        } catch (org.springframework.security.core.AuthenticationException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "The email or password you entered is incorrect.");
        }
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!user.isEmailVerified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Verify your email before signing in. Enter the six-digit code or use the magic link we emailed you. You can request a new email if needed.");
        }
        auditEvents.record(user.getId(), "USER", user.getId(), "USER_LOGIN",
                Map.of("rememberMe", request.rememberMe()));
        emailDelivery.send(user.getEmail(), "New sign-in to your PaySplit account",
                "A successful sign-in to your PaySplit account was just detected.\n\n"
                + "If this was you, no action is needed. If you do not recognise this activity, "
                + "change your password immediately and contact PaySplit support.\n");
        return response((UserDetails) authentication.getPrincipal(), request.rememberMe());
    }

    private AuthResponse response(UserDetails principal, boolean rememberMe) {
        return new AuthResponse(
                jwtService.issueToken(principal, rememberMe),
                "Bearer",
                jwtService.getExpirationMillis(rememberMe) / 1000
        );
    }
}
