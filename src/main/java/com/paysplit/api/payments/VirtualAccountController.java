package com.paysplit.api.payments;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/virtual-accounts")
public class VirtualAccountController {
    private final FlutterwaveVirtualAccountService accounts;
    public VirtualAccountController(FlutterwaveVirtualAccountService accounts) { this.accounts = accounts; }

    @PostMapping
    public ResponseEntity<VirtualAccountResponse> create(
            @AuthenticationPrincipal UserDetails principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateVirtualAccountRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(accounts.create(principal.getUsername(), idempotencyKey, request));
    }

    @PostMapping("/permanent")
    public ResponseEntity<VirtualAccountResponse> createPermanent(
            @AuthenticationPrincipal UserDetails principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreatePermanentVirtualAccountRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(accounts.createPermanent(principal.getUsername(), idempotencyKey, request));
    }

    @GetMapping
    public List<VirtualAccountResponse> list(@AuthenticationPrincipal UserDetails principal) {
        return accounts.list(principal.getUsername());
    }
}
