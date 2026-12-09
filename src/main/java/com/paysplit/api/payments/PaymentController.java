package com.paysplit.api.payments;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {
    private final PaymentService service;
    public PaymentController(PaymentService service) { this.service=service; }

    @PostMapping("/checkout")
    public CheckoutResponse checkout(@AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody CreatePaymentRequest request) {
        return service.createCheckout(principal.getUsername(), request.amountMinor());
    }

    @PostMapping("/verify")
    public PaymentVerificationResponse verify(@AuthenticationPrincipal UserDetails principal,
            @RequestParam String tx_ref, @RequestParam String transaction_id) {
        return service.verifyAndFulfilForUser(principal.getUsername(), tx_ref, transaction_id);
    }

    @PostMapping("/webhook")
    public ResponseEntity<Void> webhook(@RequestHeader(value="verif-hash", required=false) String hash,
            @RequestBody JsonNode body) {
        if (!service.validWebhookHash(hash)) return ResponseEntity.status(401).build();
        service.processWebhook(body);
        return ResponseEntity.ok().build();
    }
}
