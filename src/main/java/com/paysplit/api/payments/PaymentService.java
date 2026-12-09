package com.paysplit.api.payments;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paysplit.api.deposits.DepositResponse;
import com.paysplit.api.deposits.DepositService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentService {
    private final PaymentRepository payments;
    private final AppUserRepository users;
    private final DepositService deposits;
    private final FlutterwaveProperties properties;
    private final ObjectMapper mapper;
    private final RestClient client = RestClient.builder().baseUrl("https://api.flutterwave.com/v3").build();

    public PaymentService(PaymentRepository payments, AppUserRepository users, DepositService deposits,
            FlutterwaveProperties properties, ObjectMapper mapper) {
        this.payments=payments; this.users=users; this.deposits=deposits;
        this.properties=properties; this.mapper=mapper;
    }

    @Transactional
    public CheckoutResponse createCheckout(String email, long amountMinor) {
        if (amountMinor <= 0 || amountMinor > 100_000_000_00L)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid payment amount.");
        requireConfigured();
        AppUser user=users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        String ref="PS-"+UUID.randomUUID();
        PaymentEntity payment=payments.save(new PaymentEntity(user.getId(), ref, amountMinor, "NGN"));
        BigDecimal naira=BigDecimal.valueOf(amountMinor).divide(BigDecimal.valueOf(100), 2, RoundingMode.UNNECESSARY);
        Map<String,Object> payload=Map.of(
            "tx_ref", ref, "amount", naira, "currency", "NGN",
            "redirect_url", properties.redirectUrl(),
            "customer", Map.of("email", user.getEmail(), "name", user.getFullName()),
            "customizations", Map.of("title", "PaySplit", "description", "PaySplit income allocation deposit")
        );
        try {
            JsonNode response=client.post().uri("/payments")
                .header(HttpHeaders.AUTHORIZATION, "Bearer "+properties.secretKey())
                .contentType(MediaType.APPLICATION_JSON).body(payload).retrieve().body(JsonNode.class);
            String status=response == null ? "" : response.path("status").asText();
            String link=response == null ? "" : response.path("data").path("link").asText();
            if (!"success".equalsIgnoreCase(status) || !link.startsWith("https://checkout.flutterwave.com/"))
                throw new IllegalStateException("Flutterwave did not return a valid checkout link.");
            payment.setCheckoutUrl(link);
            return new CheckoutResponse(ref, link, payment.getStatus());
        } catch (Exception ex) {
            payment.markFailed();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Unable to start Flutterwave checkout.", ex);
        }
    }

    @Transactional
    public PaymentVerificationResponse verifyAndFulfilForUser(String email, String txRef, String transactionId) {
        AppUser user=users.findByEmailIgnoreCase(email)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        PaymentEntity payment=payments.findByTxRef(txRef)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment reference not found."));
        if (!payment.getUserId().equals(user.getId()))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment reference not found.");
        return verifyAndFulfil(txRef, transactionId);
    }

    @Transactional
    public PaymentVerificationResponse verifyAndFulfil(String txRef, String transactionId) {
        requireConfigured();
        if (txRef == null || txRef.isBlank() || transactionId == null || !transactionId.matches("[0-9]{1,30}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment reference.");
        PaymentEntity payment=payments.findLockedByTxRef(txRef)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment reference not found."));
        if ("SUCCESSFUL".equals(payment.getStatus())) {
            return new PaymentVerificationResponse(txRef, "SUCCESSFUL", null);
        }
        JsonNode response;
        try {
            response=client.get().uri("/transactions/{id}/verify", transactionId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer "+properties.secretKey())
                .retrieve().body(JsonNode.class);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not verify payment with Flutterwave.", ex);
        }
        JsonNode data=response == null ? null : response.path("data");
        boolean valid=data != null
            && "success".equalsIgnoreCase(response.path("status").asText())
            && "successful".equalsIgnoreCase(data.path("status").asText())
            && transactionId.equals(data.path("id").asText())
            && txRef.equals(data.path("tx_ref").asText())
            && "NGN".equalsIgnoreCase(data.path("currency").asText())
            && data.path("amount").decimalValue().compareTo(
                BigDecimal.valueOf(payment.getAmountMinor()).movePointLeft(2)) == 0;
        if (!valid) {
            if (data != null && ("failed".equalsIgnoreCase(data.path("status").asText())
                    || "cancelled".equalsIgnoreCase(data.path("status").asText()))) payment.markFailed();
            return new PaymentVerificationResponse(txRef, "PENDING_OR_UNVERIFIED", null);
        }
        payment.markSuccessful(transactionId);
        DepositResponse deposit=deposits.recordVerifiedDeposit(
            users.findById(payment.getUserId()).orElseThrow().getEmail(),
            txRef, payment.getAmountMinor(), payment.getCurrency());
        return new PaymentVerificationResponse(txRef, "SUCCESSFUL", deposit);
    }

    public boolean validWebhookHash(String supplied) {
        String expected=properties.webhookHash();
        if (expected == null || expected.isBlank() || supplied == null) return false;
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8));
    }

    @Transactional
    public PaymentVerificationResponse processWebhook(JsonNode body) {
        JsonNode data=body.path("data");
        String txRef=data.path("tx_ref").asText(null);
        String id=data.path("id").asText(null);
        return verifyAndFulfil(txRef, id);
    }

    private void requireConfigured() {
        if (properties.secretKey()==null || properties.secretKey().isBlank()
                || properties.redirectUrl()==null || properties.redirectUrl().isBlank())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Flutterwave is not configured on the server.");
    }
}
