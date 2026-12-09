package com.paysplit.api.wallet;

import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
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
}
