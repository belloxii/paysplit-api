package com.paysplit.api.beneficiaries;

import com.paysplit.api.common.PageResponse;
import com.paysplit.api.transfers.TransferResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/beneficiaries")
public class BeneficiaryController {
    private final BeneficiaryService service;
    public BeneficiaryController(BeneficiaryService service) { this.service = service; }

    @GetMapping("/banks")
    public List<BankResponse> banks() { return service.banks(); }

    @PostMapping("/resolve")
    public ResponseEntity<?> resolve(@AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody ResolveBeneficiaryRequest request) {
        try {
            return ResponseEntity.ok(service.resolve(principal.getUsername(), request));
        } catch (ResponseStatusException exception) {
            // Keep this provider detail scoped to beneficiary resolution. Do not enable
            // global Spring error-message exposure for unrelated endpoints.
            String message = exception.getReason();
            if (message == null || message.isBlank()) {
                message = "PaySplit could not resolve this beneficiary. Please retry.";
            }
            HttpStatus status = HttpStatus.valueOf(exception.getStatusCode().value());
            return ResponseEntity.status(exception.getStatusCode()).body(Map.of(
                    "status", status.value(),
                    "error", status.getReasonPhrase(),
                    "message", message,
                    "detail", message,
                    "path", "/api/v1/beneficiaries/resolve"));
        }
    }

    @PostMapping
    public BeneficiaryResponse create(@AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody ResolveBeneficiaryRequest request) {
        return service.create(principal.getUsername(), request);
    }

    @GetMapping
    public List<BeneficiaryResponse> list(@AuthenticationPrincipal UserDetails principal) {
        return service.list(principal.getUsername());
    }

    @GetMapping("/{beneficiaryId}")
    public BeneficiaryService.BeneficiaryDetail detail(@AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID beneficiaryId) {
        return service.detail(principal.getUsername(), beneficiaryId);
    }

    @GetMapping("/{beneficiaryId}/transfers")
    public PageResponse<TransferResponse> transfers(@AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID beneficiaryId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return service.transferHistory(principal.getUsername(), beneficiaryId, page, size);
    }

    @PutMapping("/{beneficiaryId}")
    public BeneficiaryResponse update(@AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID beneficiaryId,
            @Valid @RequestBody BeneficiaryUpdateRequest request) {
        return service.update(principal.getUsername(), beneficiaryId, request);
    }

    @DeleteMapping("/{beneficiaryId}")
    public ResponseEntity<Void> archive(@AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID beneficiaryId) {
        service.archive(principal.getUsername(), beneficiaryId);
        return ResponseEntity.noContent().build();
    }
}
