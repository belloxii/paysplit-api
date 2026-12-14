package com.paysplit.api.payments;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments/flutterwave")
public class FlutterwavePaymentController {
    private final FlutterwavePaymentService payments;
    public FlutterwavePaymentController(FlutterwavePaymentService payments) { this.payments = payments; }

    @PostMapping("/checkout")
    public ResponseEntity<PaymentIntentResponse> checkout(
            @AuthenticationPrincipal UserDetails principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateFlutterwaveCheckoutRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(payments.createCheckout(principal.getUsername(), idempotencyKey, request));
    }

    @GetMapping("/verify")
    public PaymentIntentResponse verify(
            @AuthenticationPrincipal UserDetails principal,
            @RequestParam String txRef,
            @RequestParam long transactionId) {
        return payments.verifyForUser(principal.getUsername(), txRef, transactionId);
    }
}
