package com.paysplit.api.wallet;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/savings-wallets")
public class SavingsWalletController {
    private final SavingsWalletService service;
    public SavingsWalletController(SavingsWalletService service) { this.service = service; }

    @GetMapping
    public List<SavingsWalletResponse> list(@AuthenticationPrincipal UserDetails principal) {
        return service.list(principal.getUsername());
    }

    @GetMapping("/{id}/activity")
    public List<WalletActivityResponse> activity(@AuthenticationPrincipal UserDetails principal, @PathVariable UUID id) {
        return service.activity(principal.getUsername(), id);
    }

    @PostMapping
    public ResponseEntity<SavingsWalletResponse> create(@AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody SavingsWalletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(principal.getUsername(), request));
    }

    @PutMapping("/{id}")
    public SavingsWalletResponse update(@AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID id, @Valid @RequestBody SavingsWalletRequest request) {
        return service.update(principal.getUsername(), id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> archive(@AuthenticationPrincipal UserDetails principal, @PathVariable UUID id) {
        service.archive(principal.getUsername(), id);
        return ResponseEntity.noContent().build();
    }
}