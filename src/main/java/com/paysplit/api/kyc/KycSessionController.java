package com.paysplit.api.kyc;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/kyc")
public class KycSessionController {
    private final DojahKycService kyc;
    public KycSessionController(DojahKycService kyc) { this.kyc = kyc; }

    @PostMapping("/sessions")
    public KycSessionResponse start(@AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody StartKycSessionRequest request) {
        return kyc.startOrResume(principal.getUsername(), request.identityType(), request.identityNumber(), request.consent());
    }

    @GetMapping("/sessions/current")
    public KycSessionResponse current(@AuthenticationPrincipal UserDetails principal) {
        return kyc.current(principal.getUsername());
    }
}
