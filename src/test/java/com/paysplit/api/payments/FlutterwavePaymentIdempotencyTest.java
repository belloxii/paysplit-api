package com.paysplit.api.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.paysplit.api.deposits.DepositService;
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

class FlutterwavePaymentIdempotencyTest {

    @Test
    void repeatedSuccessfulVerificationReturnsExistingResultWithoutRecordingAnotherDeposit() {
        String email = "payment-" + UUID.randomUUID() + "@example.test";
        AppUserRepository users = mock(AppUserRepository.class);
        PaymentIntentRepository intents = mock(PaymentIntentRepository.class);
        VirtualAccountRepository accounts = mock(VirtualAccountRepository.class);
        DepositService deposits = mock(DepositService.class);
        AppUser user = new AppUser(email, "password-hash", "Test User");
        PaymentIntentEntity intent = new PaymentIntentEntity(
                user.getId(), "PS-VERIFY-ONCE", "verify-once", "fingerprint", 125050L, "NGN");

        when(users.findByEmailIgnoreCase(email)).thenReturn(Optional.of(user));
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        when(intents.findByTxRefAndUserId(intent.getTxRef(), user.getId())).thenReturn(Optional.of(intent));
        when(intents.findByIdForUpdate(intent.getId())).thenReturn(Optional.of(intent));

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.flutterwave.com/v3/transactions/991/verify"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"status":"success","data":{"tx_ref":"PS-VERIFY-ONCE",
                        "currency":"NGN","amount":1250.50,"status":"successful"}}
                        """, MediaType.APPLICATION_JSON));

        FlutterwavePaymentService service = new FlutterwavePaymentService(
                users, intents, accounts, deposits, builder,
                "https://api.flutterwave.com/v3", "FLWSECK_TEST-secret",
                "https://example.test/return", "https://frontend.example.test");

        PaymentIntentResponse first = service.verifyForUser(email, intent.getTxRef(), 991);
        PaymentIntentResponse retry = service.verifyForUser(email, intent.getTxRef(), 991);

        assertThat(first.status()).isEqualTo("SUCCESSFUL");
        assertThat(retry.status()).isEqualTo("SUCCESSFUL");
        assertThat(retry.id()).isEqualTo(first.id());
        verify(deposits).recordFlutterwaveDeposit(email, intent.getTxRef(), 125050L);
        server.verify();
    }

    @Test
    void successfulIntentRejectsADifferentProviderTransactionId() {
        String email = "payment-" + UUID.randomUUID() + "@example.test";
        AppUserRepository users = mock(AppUserRepository.class);
        PaymentIntentRepository intents = mock(PaymentIntentRepository.class);
        VirtualAccountRepository accounts = mock(VirtualAccountRepository.class);
        DepositService deposits = mock(DepositService.class);
        AppUser user = new AppUser(email, "password-hash", "Test User");
        PaymentIntentEntity intent = new PaymentIntentEntity(
                user.getId(), "PS-VERIFY-CONFLICT", "verify-conflict", "fingerprint", 10000L, "NGN");
        intent.markSuccessful("991");

        when(users.findByEmailIgnoreCase(email)).thenReturn(Optional.of(user));
        when(intents.findByTxRefAndUserId(intent.getTxRef(), user.getId())).thenReturn(Optional.of(intent));
        when(intents.findByIdForUpdate(intent.getId())).thenReturn(Optional.of(intent));

        FlutterwavePaymentService service = new FlutterwavePaymentService(
                users, intents, mock(VirtualAccountRepository.class), deposits, RestClient.builder(),
                "https://api.flutterwave.com/v3", "FLWSECK_TEST-secret",
                "https://example.test/return", "https://frontend.example.test");

        assertThatThrownBy(() -> service.verifyForUser(email, intent.getTxRef(), 992))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("different Flutterwave transaction");
        verify(deposits, never()).recordFlutterwaveDeposit(email, intent.getTxRef(), 10000L);
    }

    @Test
    void mismatchedProviderReferenceCannotCreditTheWallet() {
        String email = "payment-" + UUID.randomUUID() + "@example.test";
        AppUserRepository users = mock(AppUserRepository.class);
        PaymentIntentRepository intents = mock(PaymentIntentRepository.class);
        DepositService deposits = mock(DepositService.class);
        AppUser user = new AppUser(email, "password-hash", "Test User");
        PaymentIntentEntity intent = new PaymentIntentEntity(
                user.getId(), "PS-EXPECTED-REF", "verify-mismatch", "fingerprint", 10000L, "NGN");

        when(users.findByEmailIgnoreCase(email)).thenReturn(Optional.of(user));
        when(intents.findByTxRefAndUserId(intent.getTxRef(), user.getId())).thenReturn(Optional.of(intent));
        when(intents.findByIdForUpdate(intent.getId())).thenReturn(Optional.of(intent));

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.flutterwave.com/v3/transactions/993/verify"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"status":"success","data":{"tx_ref":"PS-UNRELATED-REF",
                        "currency":"NGN","amount":"100.00","status":"successful"}}
                        """, MediaType.APPLICATION_JSON));

        FlutterwavePaymentService service = new FlutterwavePaymentService(
                users, intents, mock(VirtualAccountRepository.class), deposits, builder,
                "https://api.flutterwave.com/v3", "FLWSECK_TEST-secret",
                "https://example.test/return", "https://frontend.example.test");

        assertThatThrownBy(() -> service.verifyForUser(email, intent.getTxRef(), 993))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("do not match");
        verify(deposits, never()).recordFlutterwaveDeposit(email, intent.getTxRef(), 10000L);
        server.verify();
    }
}
