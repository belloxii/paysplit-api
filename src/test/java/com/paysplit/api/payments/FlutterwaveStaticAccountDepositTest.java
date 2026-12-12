package com.paysplit.api.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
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

class FlutterwaveStaticAccountDepositTest {
    @Test
    void recordsEachVerifiedTransferWithoutClosingTheStaticAccount() {
        AppUserRepository users = mock(AppUserRepository.class);
        PaymentIntentRepository intents = mock(PaymentIntentRepository.class);
        VirtualAccountRepository accounts = mock(VirtualAccountRepository.class);
        DepositService deposits = mock(DepositService.class);
        UUID userId = UUID.randomUUID();
        AppUser user = new AppUser("customer@example.com", "password-hash", "Ada Okafor");
        VirtualAccountEntity account = new VirtualAccountEntity(
                userId, "PSSTATIC-TEST-REF", "setup-key", "fingerprint",
                "0123456789", "Flutterwave MFB", "FLW-STATIC-REF", "Permanent collection account");

        when(intents.findByTxRef(account.getTxRef())).thenReturn(Optional.empty());
        when(accounts.findByTxRef(account.getTxRef())).thenReturn(Optional.of(account));
        when(users.findById(userId)).thenReturn(Optional.of(user));

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.flutterwave.com/v3/transactions/77/verify"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                    {
                      "status": "success",
                      "data": {
                        "tx_ref": "PSSTATIC-TEST-REF",
                        "currency": "NGN",
                        "status": "successful",
                        "amount": "1250.50"
                      }
                    }
                    """, MediaType.APPLICATION_JSON));

        FlutterwavePaymentService service = new FlutterwavePaymentService(
                users, intents, accounts, deposits, builder,
                "https://api.flutterwave.com/v3", "FLWSECK_TEST-secret", "https://example.test/return", "https://frontend.example.test");

        service.verifyWebhook(account.getTxRef(), 77);

        assertThat(account.getAccountType()).isEqualTo("STATIC");
        assertThat(account.getStatus()).isEqualTo("ACTIVE");
        verify(deposits).recordFlutterwaveDeposit("customer@example.com", "FLW-VA-77", 125050L);
        server.verify();
    }
}
