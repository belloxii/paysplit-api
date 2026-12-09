package com.paysplit.api.rules;

import com.paysplit.api.allocation.AllocationPreview;
import com.paysplit.api.allocation.AllocationPreviewRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class AllocationRuleController {

    private final AllocationRuleService service;

    public AllocationRuleController(AllocationRuleService service) {
        this.service = service;
    }

    @GetMapping("/rules")
    public List<AllocationRuleResponse> list(@AuthenticationPrincipal UserDetails principal) {
        return service.list(principal.getUsername());
    }

    @PostMapping("/rules")
    public ResponseEntity<AllocationRuleResponse> create(
            @AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody AllocationRuleRequest request) {
        AllocationRuleResponse created = service.create(principal.getUsername(), request);
        return ResponseEntity.created(URI.create("/api/v1/rules/" + created.id())).body(created);
    }

    @PutMapping("/rules/{id}")
    public AllocationRuleResponse update(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID id,
            @Valid @RequestBody AllocationRuleRequest request) {
        return service.update(principal.getUsername(), id, request);
    }

    @DeleteMapping("/rules/{id}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID id) {
        service.delete(principal.getUsername(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/allocations/preview")
    public AllocationPreview preview(
            @AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody AllocationPreviewRequest request) {
        return service.preview(principal.getUsername(), request.depositAmountMinor());
    }
}
