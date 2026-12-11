package com.paysplit.api.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.paysplit.api.kyc.KycSessionEntity;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class FlutterwavePermanentVirtualAccountTest {
    @Test
    void createsReusableAccountOnlyAfterApprovedKycAndConsent() {
        AppUserRepository users = org.mockito.Mockito.mock(AppUserRepository.class);
        VirtualAccountRepository accounts = org.mockito.Mockito.mock(VirtualAccountRepository.class);
        KycSessionRepository kycSessions = org.mockito.Mockito.mock(KycSessionRepository.class);
        AppUser user = new AppUser("customer@example.com", "password-hash", "Ada Okafor");
        user.updateProfile("Ada Okafor", "+2348012345678", "NG", "NGN", "Example Employer");
        KycSessionEntity session = new KycSessionEntity(UUID.randomUUID(), "KYC-TEST-1");
        session.updateStatus("APPROVED");

        when(users.findByEmailIgnoreCaseForUpdate("customer@example.com")).thenReturn(Optional.of(user));
        when(kycSessions.findFirstByUserIdOrderByCreatedAtDesc(user.getId())).thenReturn(Optional.of(session));
        when(accounts.findByUserIdAndIdempotencyKey(user.getId(), "setup-account-1")).thenReturn(Optional.empty());
        when(accounts.findFirstByUserIdAndAccountTypeOrderByCreatedAtDesc(user.getId(), "STATIC")).thenReturn(Optional.empty());
        when(accounts.save(any(VirtualAccountEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.flutterwave.com/v3/virtual-account-numbers"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                    {
                      "email": "customer@example.com",
                      "firstname": "Ada",
                      "lastname": "Okafor",
                      "phonenumber": "+2348012345678",
                      "currency": "NGN",
                      "is_permanent": true,
                      "amount": 0,
                      "nin": "12345678901"
                    }
                    """, false))
                .andRespond(withSuccess("""
                    {
                      "status": "success",
                      "message": "Virtual account created",
                      "data": {
                        "response_code": "02",
                        "flw_ref": "FLW-STATIC-TEST",
                        "account_number": "0123456789",
                        "bank_name": "Flutterwave MFB",
                        "expiry_date": "N/A",
                        "note": "Permanent PaySplit collection account"
                      }
                    }
                    """, MediaType.APPLICATION_JSON));

        FlutterwaveVirtualAccountService service = new FlutterwaveVirtualAccountService(
                users, accounts, kycSessions, builder,
                "https://api.flutterwave.com/v3", "FLWSECK_TEST-secret");

        VirtualAccountResponse result = service.createPermanent(
                "customer@example.com", "setup-account-1",
                new CreatePermanentVirtualAccountRequest("NIN", "12345678901", true));

        assertThat(result.accountType()).isEqualTo("STATIC");
        assertThat(result.amountMinor()).isZero();
        assertThat(result.status()).isEqualTo("ACTIVE");
        assertThat(result.accountNumber()).isEqualTo("0123456789");
        server.verify();
    }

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
                users, accounts, kycSessions, RestClient.builder(),
                "https://api.flutterwave.com/v3", "FLWSECK_TEST-secret");

        assertThatThrownBy(() -> service.createPermanent(
                "customer@example.com", "setup-account-2",
                new CreatePermanentVirtualAccountRequest("BVN", "12345678901", true)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Complete and pass identity verification");
        verify(accounts, never()).save(any());
    }

    @Test
    void requiresExplicitConsent() {
        AppUserRepository users = org.mockito.Mockito.mock(AppUserRepository.class);
        VirtualAccountRepository accounts = org.mockito.Mockito.mock(VirtualAccountRepository.class);
        KycSessionRepository kycSessions = org.mockito.Mockito.mock(KycSessionRepository.class);
        FlutterwaveVirtualAccountService service = new FlutterwaveVirtualAccountService(
                users, accounts, kycSessions, RestClient.builder(),
                "https://api.flutterwave.com/v3", "FLWSECK_TEST-secret");

        assertThatThrownBy(() -> service.createPermanent(
                "customer@example.com", "setup-account-3",
                new CreatePermanentVirtualAccountRequest("NIN", "12345678901", false)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Consent is required");
        verify(users, never()).findByEmailIgnoreCaseForUpdate(any());
    }
}
