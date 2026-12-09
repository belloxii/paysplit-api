package com.paysplit.api.wallet;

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
@RequestMapping("/api/v1/wallets")
public class WalletController {
    private final WalletService wallets;
    public WalletController(WalletService wallets) { this.wallets = wallets; }

    @GetMapping
    public List<WalletAccountResponse> list(@AuthenticationPrincipal UserDetails principal) {
        return wallets.list(principal.getUsername());
    }

    @PostMapping("/allocations")
    public ResponseEntity<ManualAllocationResponse> allocate(
            @AuthenticationPrincipal UserDetails principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody ManualAllocationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(wallets.executeManualAllocation(principal.getUsername(), idempotencyKey, request));
    }
}
