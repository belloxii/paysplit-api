package com.paysplit.api.transfers;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.beneficiaries.BeneficiaryDataCrypto;
import com.paysplit.api.beneficiaries.BeneficiaryRepository;
import com.paysplit.api.deposits.AllocationEntryRepository;
import com.paysplit.api.deposits.AllocationRunRepository;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.notifications.NotificationService;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.wallet.WalletService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class FlutterwaveTransferRefundTest {
    @Test
    void verifiedFailedPayoutRefundsOnceEvenWhenWebhookIsRepeated() {
        UUID userId = UUID.randomUUID();
        UUID beneficiaryId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        TransferEntity transfer = new TransferEntity(userId, beneficiaryId, walletId,
                10_000L, "PST-FAILED-REF", "transfer-key", "fingerprint", "Salary payout");
        TransferRepository transfers = mock(TransferRepository.class);
        AllocationEntryRepository allocationEntries = mock(AllocationEntryRepository.class);
        WalletService wallets = mock(WalletService.class);
        when(transfers.findByReference(transfer.getReference())).thenReturn(Optional.of(transfer));
        when(allocationEntries.findByTransferId(transfer.getId())).thenReturn(Optional.empty());

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.flutterwave.com/v3/transfers/7788"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                    {
                      "status": "success",
                      "data": {
                        "reference": "PST-FAILED-REF",
                        "currency": "NGN",
                        "status": "FAILED",
                        "amount": 100.00
                      }
                    }
                    """, MediaType.APPLICATION_JSON));

        FlutterwaveTransferService service = new FlutterwaveTransferService(
                mock(AppUserRepository.class), mock(BeneficiaryRepository.class),
                mock(KycSessionRepository.class), mock(BeneficiaryDataCrypto.class),
                transfers, allocationEntries, mock(AllocationRunRepository.class), wallets,
                mock(AuditEventService.class), mock(NotificationService.class), builder,
                "https://api.flutterwave.com/v3", "FLWSECK_TEST-secret");

        service.verifyWebhook(transfer.getReference(), 7788);
        service.verifyWebhook(transfer.getReference(), 7788);

        org.junit.jupiter.api.Assertions.assertEquals("FAILED", transfer.getStatus());
        verify(wallets, times(1)).refundTransfer(userId, walletId, transfer.getId(), 10_000L);
        server.verify();
    }
}
