package com.paysplit.api.beneficiaries;

import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/beneficiaries")
public class BeneficiaryController {
    private final BeneficiaryService service;
    public BeneficiaryController(BeneficiaryService service) { this.service = service; }

    @GetMapping("/banks")
    public List<BankResponse> banks() { return service.banks(); }

    @PostMapping("/resolve")
    public ResolveBeneficiaryResponse resolve(@AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody ResolveBeneficiaryRequest request) {
        return service.resolve(principal.getUsername(), request);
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
}
