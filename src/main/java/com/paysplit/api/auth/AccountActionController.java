package com.paysplit.api.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AccountActionController {
    private final AccountActionService actions;
    public AccountActionController(AccountActionService actions) { this.actions = actions; }

    public record EmailRequest(@NotBlank @Email @Size(max = 320) String email) {}
    public record TokenRequest(@NotBlank String token) {}
    public record OtpRequest(@NotBlank @Pattern(regexp = "\\d{6}") String code) {}
    public record ResetRequest(@NotBlank String token, @NotBlank @Size(min = 12, max = 72) String newPassword) {}

    @PostMapping("/email-verification/request")
    public ResponseEntity<Void> requestVerification(@Valid @RequestBody EmailRequest request) {
        actions.requestVerification(request.email());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/email-verification/confirm")
    public ResponseEntity<Void> confirmVerification(@Valid @RequestBody TokenRequest request) {
        actions.verifyEmail(request.token());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/email-verification/confirm-otp")
    public ResponseEntity<Void> confirmVerificationOtp(@Valid @RequestBody OtpRequest request) {
        actions.verifyEmailOtp(request.code());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/password-reset/request")
    public ResponseEntity<Void> requestReset(@Valid @RequestBody EmailRequest request) {
        actions.requestPasswordReset(request.email());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/password-reset/confirm")
    public ResponseEntity<Void> confirmReset(@Valid @RequestBody ResetRequest request) {
        actions.resetPassword(request.token(), request.newPassword());
        return ResponseEntity.noContent().build();
    }
}