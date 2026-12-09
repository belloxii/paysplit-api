package com.paysplit.api.deposits;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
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
@RequestMapping("/api/v1/deposits")
public class DepositController {

    private final DepositService service;

    public DepositController(DepositService service) {
        this.service = service;
    }

    @GetMapping
    public List<DepositResponse> list(@AuthenticationPrincipal UserDetails principal) {
        return service.list(principal.getUsername());
    }

    @PostMapping("/simulate")
    public ResponseEntity<DepositResponse> simulate(
            @AuthenticationPrincipal UserDetails principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody SimulateDepositRequest request) {
        DepositResponse created = service.simulate(
                principal.getUsername(), idempotencyKey, request);
        return ResponseEntity.created(URI.create("/api/v1/deposits/" + created.id()))
                .body(created);
    }
}
