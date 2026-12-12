package com.paysplit.api.payments;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.api.beneficiaries.BeneficiaryDataCrypto;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class FlutterwavePermanentVirtualAccountTest {
    @Test
    void refusesPermanentAccountWithoutApprovedKyc() {
        AppUserRepository users = org.mockito.Mockito.mock(AppUserRepository.class);
        VirtualAccountRepository accounts = org.mockito.Mockito.mock(VirtualAccountRepository.class);
        KycSessionRepository kycSessions = org.mockito.Mockito.mock(KycSessionRepository.class);
        AppUser user = new AppUser("customer@example.com", "password-hash", "Ada Okafor");
        user.updateProfile("Ada Okafor", "+2348012345678", "NG", "NGN", null);
        when(users.findByEmailIgnoreCaseForUpdate("customer@example.com")).thenReturn(Optional.of(user));
        when(kycSessions.findFirstByUserIdOrderByCreatedAtDesc(user.getId())).thenReturn(Optional.empty());

        FlutterwaveVirtualAccountService service = new FlutterwaveVirtualAccountService(
                users, accounts, kycSessions, testCrypto(), RestClient.builder(),
                "https://api.flutterwave.com/v3", "FLWSECK_TEST-secret");

        assertThatThrownBy(() -> service.createPermanent("customer@example.com", "setup-account"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Complete identity verification");
        verify(accounts, never()).save(any());
    }

    private BeneficiaryDataCrypto testCrypto() {
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        return new BeneficiaryDataCrypto(key, key);
    }
}
