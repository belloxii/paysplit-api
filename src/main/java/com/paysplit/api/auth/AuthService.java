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

    public AuthService(
            AppUserRepository users,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtService jwtService,
            AuditEventService auditEvents) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.auditEvents = auditEvents;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists.");
        }

        AppUser saved = users.save(new AppUser(
                email,
                passwordEncoder.encode(request.password()),
                request.fullName().trim()
        ));
        auditEvents.record(saved.getId(), "USER", saved.getId(), "USER_REGISTERED",
                Map.of("email", saved.getEmail()));
        UserDetails principal = org.springframework.security.core.userdetails.User.withUsername(saved.getEmail())
                .password(saved.getPasswordHash())
                .roles("USER")
                .build();
        return response(principal);
    }

    public AuthResponse login(LoginRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        var authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(email, request.password()));
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        auditEvents.record(user.getId(), "USER", user.getId(), "USER_LOGIN",
                Map.of("rememberMe", request.rememberMe()));
        return response((UserDetails) authentication.getPrincipal(), request.rememberMe());
    }

    private AuthResponse response(UserDetails principal) {
        return response(principal, false);
    }

    private AuthResponse response(UserDetails principal, boolean rememberMe) {
        return new AuthResponse(
                jwtService.issueToken(principal, rememberMe),
                "Bearer",
                jwtService.getExpirationMillis(rememberMe) / 1000
        );
    }
}
