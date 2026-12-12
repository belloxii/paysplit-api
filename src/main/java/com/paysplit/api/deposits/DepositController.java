package com.paysplit.api.deposits;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/deposits")
public class DepositController {

    private final DepositService service;

    public DepositController(DepositService service) {
        this.service = service;
    }

    @GetMapping("/page")
    public com.paysplit.api.common.PageResponse<DepositResponse> page(
            @AuthenticationPrincipal UserDetails principal,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(
                    iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(
                    iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.page(principal.getUsername(), from, to, query, status, page, size);
    }

    @GetMapping
    public List<DepositResponse> list(@AuthenticationPrincipal UserDetails principal) {
        return service.list(principal.getUsername());
    }

    @GetMapping("/{id}")
    public DepositResponse get(@AuthenticationPrincipal UserDetails principal, @PathVariable UUID id) {
        return service.get(principal.getUsername(), id);
    }

    @PostMapping("/simulate")
    public ResponseEntity<DepositResponse> simulate(
            @AuthenticationPrincipal UserDetails principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody SimulateDepositRequest request) {
        DepositResponse created = service.simulate(
                principal.getUsername(), idempotencyKey, request);
        return ResponseEntity.ok(created);
    }
}
