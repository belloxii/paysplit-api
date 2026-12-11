package com.paysplit.api.payments;

import com.fasterxml.jackson.databind.JsonNode;
import com.paysplit.api.deposits.DepositService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class FlutterwavePaymentService {
    private final AppUserRepository users;
    private final PaymentIntentRepository intents;
    private final VirtualAccountRepository virtualAccounts;
    private final DepositService deposits;
    private final RestClient client;
    private final String secretKey;
    private final String redirectUrl;

    public FlutterwavePaymentService(
            AppUserRepository users,
            PaymentIntentRepository intents,
            VirtualAccountRepository virtualAccounts,
            DepositService deposits,
            RestClient.Builder builder,
            @Value("${app.flutterwave.base-url:https://api.flutterwave.com/v3}") String baseUrl,
            @Value("${app.flutterwave.secret-key:}") String secretKey,
            @Value("${app.flutterwave.redirect-url:}") String redirectUrl) {
        this.users = users;
        this.intents = intents;
        this.virtualAccounts = virtualAccounts;
        this.deposits = deposits;
        this.client = builder.baseUrl(baseUrl).build();
        this.secretKey = secretKey;
        this.redirectUrl = redirectUrl;
    }

    @Transactional
    public PaymentIntentResponse createCheckout(String email, String idempotencyKey,
            CreateFlutterwaveCheckoutRequest request) {
        requireConfigured();
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 160) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Idempotency-Key is required.");
        }
        if (request.amountMinor() < 100L) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The minimum checkout amount is ₦1.00.");
        }
        AppUser user = requireUser(email);
        String key = idempotencyKey.trim();
        String fingerprint = fingerprint(user.getId(), request.amountMinor());
        var existing = intents.findByUserIdAndIdempotencyKey(user.getId(), key);
        if (existing.isPresent()) {
            PaymentIntentEntity prior = existing.get();
            if (!prior.getPayloadFingerprint().equals(fingerprint)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This idempotency key was already used with a different amount.");
            }
            if (prior.getCheckoutUrl() != null) return PaymentIntentResponse.from(prior);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This payment attempt is still being prepared. Use a new idempotency key if it cannot be retried.");
        }

        String txRef = "PS-" + UUID.randomUUID();
        PaymentIntentEntity intent = intents.save(new PaymentIntentEntity(
                user.getId(), txRef, key, fingerprint, request.amountMinor(), "NGN"));
        Map<String, Object> customer = Map.of("email", user.getEmail(), "name", user.getFullName());
        Map<String, Object> body = Map.of(
                "tx_ref", txRef,
                "amount", BigDecimal.valueOf(request.amountMinor(), 2),
                "currency", "NGN",
                "redirect_url", redirectUrl,
                "customer", customer,
                "customizations", Map.of("title", "PaySplit deposit", "description", "Fund your PaySplit account"),
                "meta", Map.of("paysplit_intent_id", intent.getId().toString())
        );
        try {
            JsonNode response = client.post().uri("/payments")
                    .header("Authorization", "Bearer " + secretKey)
                    .body(body).retrieve().body(JsonNode.class);
            String status = response == null ? "" : response.path("status").asText();
            String link = response == null ? "" : response.path("data").path("link").asText();
            if (!"success".equalsIgnoreCase(status) || link.isBlank()) {
                intent.markFailed();
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Flutterwave did not return a hosted checkout link.");
            }
            intent.setCheckoutUrl(link);
            return PaymentIntentResponse.from(intent);
        } catch (RestClientException exception) {
            intent.markFailed();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Unable to create a Flutterwave checkout session.", exception);
        }
    }

    @Transactional
    public PaymentIntentResponse verifyForUser(String email, String txRef, long transactionId) {
        AppUser user = requireUser(email);
        PaymentIntentEntity intent = intents.findByTxRefAndUserId(txRef, user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment reference not found."));
        return verify(intent, transactionId);
    }

    @Transactional
    public PaymentIntentResponse reconcileForAdmin(UUID intentId) {
        PaymentIntentEntity intent = intents.findById(intentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment intent not found."));
        String providerId = intent.getProviderTransactionId();
        if (providerId == null || !providerId.matches("[0-9]{1,30}")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No verified Flutterwave transaction ID is stored for this payment yet.");
        }
        return verify(intent, Long.parseLong(providerId));
    }

    @Transactional
    public void verifyWebhook(String txRef, long transactionId) {
        var intent = intents.findByTxRef(txRef);
        if (intent.isPresent()) {
            verify(intent.get(), transactionId);
            return;
        }
        var account = virtualAccounts.findByTxRef(txRef);
        if (account.isPresent()) {
            verifyVirtualAccount(account.get(), transactionId);
        }
    }

    private void verifyVirtualAccount(VirtualAccountEntity account, long transactionId) {
        requireSecretConfigured();
        if (transactionId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Flutterwave transaction ID is required.");
        }
        boolean staticAccount = "STATIC".equals(account.getAccountType());
        if (!staticAccount && "PAID".equals(account.getStatus())) return;
        try {
            JsonNode response = client.get().uri("/transactions/{id}/verify", transactionId)
                    .header("Authorization", "Bearer " + secretKey)
                    .retrieve().body(JsonNode.class);
            JsonNode data = response == null ? null : response.path("data");
            if (data == null || data.isMissingNode()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Flutterwave returned an invalid verification response.");
            }
            String providerRef = data.path("tx_ref").asText();
            String currency = data.path("currency").asText();
            String providerStatus = data.path("status").asText();
            BigDecimal amount;
            try {
                amount = new BigDecimal(data.path("amount").asText("0"));
            } catch (NumberFormatException exception) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Flutterwave returned an invalid payment amount.", exception);
            }
            BigDecimal expected = BigDecimal.valueOf(account.getAmountMinor(), 2);
            if (!account.getTxRef().equals(providerRef) || !"NGN".equalsIgnoreCase(currency)
                    || amount.signum() <= 0 || (!staticAccount && amount.compareTo(expected) != 0)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Flutterwave virtual-account payment does not match the expected amount and reference.");
            }
            if ("successful".equalsIgnoreCase(providerStatus)) {
                if (!staticAccount) account.markPaid();
                AppUser user = users.findById(account.getUserId())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
                long receivedAmountMinor = amount.movePointRight(2).longValueExact();
                String depositReference = staticAccount ? "FLW-VA-" + transactionId : account.getTxRef();
                deposits.recordFlutterwaveDeposit(user.getEmail(), depositReference, receivedAmountMinor);
            } else if ("failed".equalsIgnoreCase(providerStatus) || "cancelled".equalsIgnoreCase(providerStatus)) {
                account.markFailed();
            }
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Unable to verify the Flutterwave virtual-account payment.", exception);
        } catch (ArithmeticException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Flutterwave returned an invalid payment amount.", exception);
        }
    }

    private PaymentIntentResponse verify(PaymentIntentEntity intent, long transactionId) {
        requireSecretConfigured();
        if (transactionId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Flutterwave transaction ID is required.");
        }
        try {
            JsonNode response = client.get().uri("/transactions/{id}/verify", transactionId)
                    .header("Authorization", "Bearer " + secretKey)
                    .retrieve().body(JsonNode.class);
            JsonNode data = response == null ? null : response.path("data");
            if (data == null || data.isMissingNode()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Flutterwave returned an invalid verification response.");
            }
            String providerRef = data.path("tx_ref").asText();
            String currency = data.path("currency").asText();
            String providerStatus = data.path("status").asText();
            BigDecimal amount = data.path("amount").decimalValue();
            BigDecimal expected = BigDecimal.valueOf(intent.getAmountMinor(), 2);
            if (!intent.getTxRef().equals(providerRef) || !intent.getCurrency().equalsIgnoreCase(currency)
                    || amount.compareTo(expected) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Flutterwave transaction details do not match the expected payment.");
            }
            intent.setProviderTransactionId(Long.toString(transactionId));
            if ("successful".equalsIgnoreCase(providerStatus)) {
                intent.markSuccessful(Long.toString(transactionId));
                AppUser user = users.findById(intent.getUserId())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
                deposits.recordFlutterwaveDeposit(user.getEmail(), intent.getTxRef(), intent.getAmountMinor());
            } else if ("failed".equalsIgnoreCase(providerStatus) || "cancelled".equalsIgnoreCase(providerStatus)) {
                intent.markFailed();
            }
            return PaymentIntentResponse.from(intent);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Unable to verify the Flutterwave transaction.", exception);
        }
    }

    private AppUser requireUser(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private void requireConfigured() {
        requireSecretConfigured();
        if (redirectUrl == null || redirectUrl.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Flutterwave is not configured. Set the server-side test key and redirect URL.");
        }
    }

    private void requireSecretConfigured() {
        if (secretKey == null || secretKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Flutterwave server credentials are not configured.");
        }
    }

    private String fingerprint(UUID userId, long amountMinor) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((userId + ":" + amountMinor + ":NGN").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }
}
