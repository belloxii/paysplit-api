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
    private final String frontendUrl;

    public FlutterwavePaymentService(
            AppUserRepository users,
            PaymentIntentRepository intents,
            VirtualAccountRepository virtualAccounts,
            DepositService deposits,
            RestClient.Builder builder,
            @Value("${app.flutterwave.base-url:https://api.flutterwave.com/v3}") String baseUrl,
            @Value("${app.flutterwave.secret-key:}") String secretKey,
            @Value("${app.flutterwave.redirect-url:}") String redirectUrl,
            @Value("${app.frontend-url:http://localhost:3000}") String frontendUrl) {
        this.users = users;
        this.intents = intents;
        this.virtualAccounts = virtualAccounts;
        this.deposits = deposits;
        this.client = builder.baseUrl(baseUrl).build();
        this.secretKey = secretKey;
        this.redirectUrl = redirectUrl;
        this.frontendUrl = frontendUrl;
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
    public PaymentIntentResponse createAdminSalaryPayIn(String adminEmail, UUID targetUserId,
            String idempotencyKey, CreateFlutterwaveCheckoutRequest request) {
        requireConfigured();
        if (secretKey == null || !secretKey.startsWith("FLWSECK_TEST-")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Administrator salary pay-ins are restricted to a Flutterwave test secret key.");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Idempotency-Key is required.");
        }
        if (request.amountMinor() < 100L) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The minimum salary test pay-in is ₦1.00.");
        }

        AppUser admin = requireUser(adminEmail);
        if (!"ADMIN".equalsIgnoreCase(admin.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access is required.");
        }
        AppUser target = users.findById(targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Target user not found."));
        VirtualAccountEntity salaryAccount = virtualAccounts
                .findFirstByUserIdAndAccountTypeOrderByCreatedAtDesc(targetUserId, "STATIC")
                .filter(account -> "ACTIVE".equalsIgnoreCase(account.getStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "The selected user does not have an active salary collection account."));

        String key = "ADMIN-" + admin.getId() + "-" + idempotencyKey.trim();
        String payloadFingerprint = fingerprint(target.getId(), request.amountMinor());
        var existing = intents.findByUserIdAndIdempotencyKey(target.getId(), key);
        if (existing.isPresent()) {
            PaymentIntentEntity prior = existing.get();
            if (!prior.getPayloadFingerprint().equals(payloadFingerprint)
                    || !admin.getId().equals(prior.getAdminInitiatedBy())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This idempotency key was already used for a different salary pay-in.");
            }
            if (prior.getCheckoutUrl() != null) return PaymentIntentResponse.from(prior);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This salary pay-in is still being prepared. Use a new idempotency key if it cannot be retried.");
        }

        String txRef = "PS-ADMIN-" + UUID.randomUUID();
        PaymentIntentEntity intent = intents.save(new PaymentIntentEntity(
                target.getId(), txRef, key, payloadFingerprint, request.amountMinor(), "NGN", admin.getId()));
        Map<String, Object> customer = Map.of("email", admin.getEmail(), "name", admin.getFullName());
        Map<String, Object> body = Map.of(
                "tx_ref", txRef,
                "amount", BigDecimal.valueOf(request.amountMinor(), 2),
                "currency", "NGN",
                "redirect_url", frontendUrl.replaceAll("/+$", "") + "/admin/salary-payins/return",
                "customer", customer,
                "customizations", Map.of("title", "PaySplit salary test pay-in",
                        "description", "Sandbox salary funding for " + target.getFullName()),
                "meta", Map.of("paysplit_intent_id", intent.getId().toString(),
                        "admin_initiated_by", admin.getId().toString(),
                        "salary_user_id", target.getId().toString(),
                        "salary_account_reference", salaryAccount.getTxRef(),
                        "environment", "TEST")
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
                        "Flutterwave did not return a hosted salary test pay-in link.");
            }
            intent.setCheckoutUrl(link);
            return PaymentIntentResponse.from(intent);
        } catch (RestClientException exception) {
            intent.markFailed();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Unable to create the Flutterwave salary test pay-in.", exception);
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
    public PaymentIntentResponse verifyAdminSalaryPayIn(String adminEmail, String txRef, long transactionId) {
        AppUser admin = requireUser(adminEmail);
        if (!"ADMIN".equalsIgnoreCase(admin.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access is required.");
        }
        PaymentIntentEntity intent = intents.findByTxRef(txRef)
                .filter(item -> admin.getId().equals(item.getAdminInitiatedBy()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Administrator salary pay-in reference not found."));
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
        if (transactionId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Flutterwave transaction ID is required.");
        }

        // A webhook and the browser return can arrive at almost the same time.
        // Lock and reload the intent inside the surrounding transaction so only
        // one request can create its deposit and allocation run.
        PaymentIntentEntity lockedIntent = intents.findByIdForUpdate(intent.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment intent not found."));
        String transactionIdValue = Long.toString(transactionId);
        if ("SUCCESSFUL".equalsIgnoreCase(lockedIntent.getStatus())) {
            if (!transactionIdValue.equals(lockedIntent.getProviderTransactionId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This payment intent was already completed with a different Flutterwave transaction.");
            }
            return PaymentIntentResponse.from(lockedIntent);
        }

        requireSecretConfigured();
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
            BigDecimal expected = BigDecimal.valueOf(lockedIntent.getAmountMinor(), 2);
            if (!lockedIntent.getTxRef().equals(providerRef) || !lockedIntent.getCurrency().equalsIgnoreCase(currency)
                    || amount.compareTo(expected) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Flutterwave transaction details do not match the expected payment.");
            }
            lockedIntent.setProviderTransactionId(transactionIdValue);
            if ("successful".equalsIgnoreCase(providerStatus)) {
                AppUser user = users.findById(lockedIntent.getUserId())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
                if (lockedIntent.getAdminInitiatedBy() != null) {
                    deposits.recordAdminTestSalaryPayIn(user.getEmail(), lockedIntent.getTxRef(), lockedIntent.getAmountMinor());
                } else {
                    deposits.recordFlutterwaveDeposit(user.getEmail(), lockedIntent.getTxRef(), lockedIntent.getAmountMinor());
                }
                lockedIntent.markSuccessful(transactionIdValue);
            } else if ("failed".equalsIgnoreCase(providerStatus) || "cancelled".equalsIgnoreCase(providerStatus)) {
                lockedIntent.markFailed();
            }
            return PaymentIntentResponse.from(lockedIntent);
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
