package com.paysplit.api.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.paysplit.api.beneficiaries.BeneficiaryDataCrypto;
import com.paysplit.api.kyc.KycSessionEntity;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class FlutterwavePermanentVirtualAccountTest {
    private static final String MOCK_ACCOUNT_NUMBER = "0123456789";
    private static final String MOCK_BANK_NAME = "Flutterwave MFB";
    private static final String TEST_KEY = "FLWSECK_TEST-" + "x".repeat(24);

    @Test
    void refusesPermanentAccountWithoutApprovedKyc() {
        AppUserRepository users = mock(AppUserRepository.class);
        VirtualAccountRepository accounts = mock(VirtualAccountRepository.class);
        KycSessionRepository kycSessions = mock(KycSessionRepository.class);
        AppUser user = user("customer@example.com");
        when(users.findByEmailIgnoreCaseForUpdate(user.getEmail())).thenReturn(Optional.of(user));
        when(kycSessions.findFirstByUserIdOrderByCreatedAtDesc(user.getId())).thenReturn(Optional.empty());

        FlutterwaveVirtualAccountService service = new FlutterwaveVirtualAccountService(
                users, accounts, kycSessions, mock(BeneficiaryDataCrypto.class), RestClient.builder(),
                "https://api.flutterwave.com/v3", TEST_KEY);

        assertThatThrownBy(() -> service.createPermanent(user.getEmail(), "setup-account"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Complete identity verification");
        verify(accounts, never()).save(any());
    }

    @Test
    void allowsDifferentCustomersToReceiveTheSameMockAccountNumberInTestMode() {
        AppUserRepository users = mock(AppUserRepository.class);
        VirtualAccountRepository accounts = mock(VirtualAccountRepository.class);
        KycSessionRepository kycSessions = mock(KycSessionRepository.class);
        BeneficiaryDataCrypto crypto = mock(BeneficiaryDataCrypto.class);
        when(crypto.decrypt("encrypted-test-identity")).thenReturn("1".repeat(11));

        AppUser firstUser = user("first@example.com");
        AppUser secondUser = user("second@example.com");
        when(users.findByEmailIgnoreCaseForUpdate(firstUser.getEmail())).thenReturn(Optional.of(firstUser));
        when(users.findByEmailIgnoreCaseForUpdate(secondUser.getEmail())).thenReturn(Optional.of(secondUser));
        when(kycSessions.findFirstByUserIdOrderByCreatedAtDesc(firstUser.getId()))
                .thenReturn(Optional.of(approvedKyc()));
        when(kycSessions.findFirstByUserIdOrderByCreatedAtDesc(secondUser.getId()))
                .thenReturn(Optional.of(approvedKyc()));
        when(accounts.findByUserIdAndIdempotencyKey(firstUser.getId(), "first-key")).thenReturn(Optional.empty());
        when(accounts.findByUserIdAndIdempotencyKey(secondUser.getId(), "second-key")).thenReturn(Optional.empty());
        when(accounts.findFirstByUserIdAndAccountTypeOrderByCreatedAtDesc(firstUser.getId(), "STATIC"))
                .thenReturn(Optional.empty());
        when(accounts.findFirstByUserIdAndAccountTypeOrderByCreatedAtDesc(secondUser.getId(), "STATIC"))
                .thenReturn(Optional.empty());
        when(accounts.save(any(VirtualAccountEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        for (int i = 0; i < 2; i++) {
            server.expect(requestTo("https://api.flutterwave.com/v3/virtual-account-numbers"))
                    .andExpect(method(HttpMethod.POST))
                    .andRespond(withSuccess("""
                        {
                          "status": "success",
                          "data": {
                            "response_code": "02",
                            "account_number": "0123456789",
                            "bank_name": "Flutterwave MFB",
                            "flw_ref": "FLW-MOCK-REFERENCE",
                            "note": "Mock collection account"
                          }
                        }
                        """, MediaType.APPLICATION_JSON));
        }

        FlutterwaveVirtualAccountService service = new FlutterwaveVirtualAccountService(
                users, accounts, kycSessions, crypto, builder,
                "https://api.flutterwave.com/v3", TEST_KEY);

        VirtualAccountResponse first = service.createPermanent(firstUser.getEmail(), "first-key");
        VirtualAccountResponse second = service.createPermanent(secondUser.getEmail(), "second-key");

        assertThat(first.accountNumber()).isEqualTo(MOCK_ACCOUNT_NUMBER);
        assertThat(second.accountNumber()).isEqualTo(MOCK_ACCOUNT_NUMBER);
        assertThat(first.txRef()).isNotEqualTo(second.txRef());
        verify(accounts, never()).existsByBankNameIgnoreCaseAndAccountNumberAndUserIdNot(
                MOCK_BANK_NAME, MOCK_ACCOUNT_NUMBER, firstUser.getId());
        server.verify();
    }

    @Test
    void rejectsAnAccountNumberAlreadyAssignedToAnotherCustomerInLiveMode() {
        AppUserRepository users = mock(AppUserRepository.class);
        VirtualAccountRepository accounts = mock(VirtualAccountRepository.class);
        KycSessionRepository kycSessions = mock(KycSessionRepository.class);
        BeneficiaryDataCrypto crypto = mock(BeneficiaryDataCrypto.class);
        when(crypto.decrypt("encrypted-test-identity")).thenReturn("1".repeat(11));
        AppUser user = user("live-customer@example.com");

        when(users.findByEmailIgnoreCaseForUpdate(user.getEmail())).thenReturn(Optional.of(user));
        when(kycSessions.findFirstByUserIdOrderByCreatedAtDesc(user.getId()))
                .thenReturn(Optional.of(approvedKyc()));
        when(accounts.findByUserIdAndIdempotencyKey(user.getId(), "live-key")).thenReturn(Optional.empty());
        when(accounts.findFirstByUserIdAndAccountTypeOrderByCreatedAtDesc(user.getId(), "STATIC"))
                .thenReturn(Optional.empty());
        when(accounts.existsByBankNameIgnoreCaseAndAccountNumberAndUserIdNot(
                MOCK_BANK_NAME, MOCK_ACCOUNT_NUMBER, user.getId())).thenReturn(true);

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.flutterwave.com/v3/virtual-account-numbers"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                    {
                      "status": "success",
                      "data": {
                        "response_code": "02",
                        "account_number": "0123456789",
                        "bank_name": "Flutterwave MFB",
                        "flw_ref": "FLW-LIVE-REFERENCE",
                        "note": "Collection account"
                      }
                    }
                    """, MediaType.APPLICATION_JSON));

        FlutterwaveVirtualAccountService service = new FlutterwaveVirtualAccountService(
                users, accounts, kycSessions, crypto, builder,
                "https://api.flutterwave.com/v3", "FLWSECK-" + "x".repeat(24));

        assertThatThrownBy(() -> service.createPermanent(user.getEmail(), "live-key"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already assigned to another customer");
        verify(accounts, never()).save(any());
        server.verify();
    }

    private AppUser user(String email) {
        AppUser user = new AppUser(email, "password-hash", "Ada Okafor");
        user.updateProfile("Ada Okafor", "+2348012345678", "NG", "NGN", null);
        return user;
    }

    private KycSessionEntity approvedKyc() {
        KycSessionEntity session = mock(KycSessionEntity.class);
        when(session.getStatus()).thenReturn("APPROVED");
        when(session.getCapturedIdentityType()).thenReturn("BVN");
        when(session.hasIdentityConsent()).thenReturn(true);
        when(session.getEncryptedIdentityNumber()).thenReturn("encrypted-test-identity");
        when(session.getIdentityMatchesDojah()).thenReturn(true);
        return session;
    }
}
