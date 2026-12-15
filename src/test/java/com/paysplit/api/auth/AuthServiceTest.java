package com.paysplit.api.auth;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.security.JwtService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

class AuthServiceTest {
    private AppUserRepository users;
    private PasswordEncoder passwords;
    private AuthenticationManager authenticationManager;
    private JwtService jwt;
    private AuditEventService audit;
    private AccountActionService accountActions;
    private EmailDeliveryService emailDelivery;
    private AuthService service;

    @BeforeEach
    void setUp() {
        users = mock(AppUserRepository.class);
        passwords = mock(PasswordEncoder.class);
        authenticationManager = mock(AuthenticationManager.class);
        jwt = mock(JwtService.class);
        audit = mock(AuditEventService.class);
        accountActions = mock(AccountActionService.class);
        emailDelivery = mock(EmailDeliveryService.class);
        service = new AuthService(users, passwords, authenticationManager, jwt, audit, accountActions, emailDelivery);
    }

    @Test
    void invalidCredentialsReturnAnActionableMessage() {
        when(authenticationManager.authenticate(any()))
                .thenThrow(new org.springframework.security.authentication.BadCredentialsException("Bad credentials"));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.login(new LoginRequest("wrong@example.com", "wrong-password", false)));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        assertEquals("The email or password you entered is incorrect.", error.getReason());
    }

    @Test
    void registrationCreatesUnverifiedAccountAndRequestsVerificationWithoutIssuingSession() {
        when(users.existsByEmailIgnoreCase("new@example.com")).thenReturn(false);
        when(passwords.encode("long-password")).thenReturn("encoded");
        when(users.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RegistrationResponse response = service.register(
                new RegisterRequest("New User", " NEW@EXAMPLE.COM ", "long-password"));

        assertEquals("Account created. Check your email for a six-digit verification code or use the alternative magic link.", response.message());
        verify(accountActions).requestVerification("new@example.com");
        verify(jwt, never()).issueToken(any(), anyBoolean());
        verify(audit).record(any(), eq("USER"), any(), eq("USER_REGISTERED"), any());
    }

    @Test
    void incompleteOtpRegistrationCanBeResumedByRequestingANewVerificationEmail() {
        AppUser pending = new AppUser("used@example.com", "encoded", "Existing User");
        when(users.findByEmailIgnoreCase("used@example.com")).thenReturn(Optional.of(pending));

        RegistrationResponse response = service.register(
                new RegisterRequest("Existing User", "USED@example.com", "long-password"));

        assertTrue(response.message().contains("has not been verified yet"));
        verify(accountActions).requestVerification("used@example.com");
        verify(users, never()).save(any(AppUser.class));
    }

    @Test
    void verifiedDuplicateEmailReturnsActionableConflict() {
        AppUser existing = new AppUser("used@example.com", "encoded", "Existing User");
        existing.markEmailVerified();
        when(users.findByEmailIgnoreCase("used@example.com")).thenReturn(Optional.of(existing));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.register(new RegisterRequest("Existing User", "USED@example.com", "long-password")));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertTrue(error.getReason().contains("Sign in or reset your password"));
        verify(accountActions, never()).requestVerification(anyString());
        verify(users, never()).save(any(AppUser.class));
    }

    @Test
    void loginRejectsCorrectPasswordUntilEmailIsVerified() {
        AppUser user = new AppUser("new@example.com", "encoded", "New User");
        when(authenticationManager.authenticate(any())).thenReturn(
                new UsernamePasswordAuthenticationToken(
                        User.withUsername("new@example.com").password("encoded").roles("USER").build(),
                        "credentials"));
        when(users.findByEmailIgnoreCase("new@example.com")).thenReturn(Optional.of(user));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.login(new LoginRequest("new@example.com", "long-password", false)));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        assertTrue(error.getReason().contains("Verify your email"));
        verify(jwt, never()).issueToken(any(), anyBoolean());
    }

    @Test
    void verifiedUserCanSignIn() {
        AppUser user = new AppUser("verified@example.com", "encoded", "Verified User");
        user.markEmailVerified();
        var principal = User.withUsername("verified@example.com").password("encoded").roles("USER").build();
        when(authenticationManager.authenticate(any())).thenReturn(
                new UsernamePasswordAuthenticationToken(principal, "credentials", principal.getAuthorities()));
        when(users.findByEmailIgnoreCase("verified@example.com")).thenReturn(Optional.of(user));
        when(jwt.issueToken(principal, false)).thenReturn("jwt");
        when(jwt.getExpirationMillis(false)).thenReturn(3_600_000L);

        AuthResponse response = service.login(new LoginRequest("verified@example.com", "long-password", false));

        assertEquals("jwt", response.accessToken());
        verify(jwt).issueToken(principal, false);
        verify(emailDelivery).send(eq("verified@example.com"),
                eq("New sign-in to your PaySplit account"), anyString());
    }
}
