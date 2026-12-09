package com.paysplit.api.payments;

import com.fasterxml.jackson.databind.JsonNode;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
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
public class FlutterwaveVirtualAccountService {
    private final AppUserRepository users;
    private final VirtualAccountRepository accounts;
    private final RestClient client;
    private final String secretKey;

    public FlutterwaveVirtualAccountService(AppUserRepository users, VirtualAccountRepository accounts,
            RestClient.Builder builder,
            @Value("${app.flutterwave.base-url:https://api.flutterwave.com/v3}") String baseUrl,
            @Value("${app.flutterwave.secret-key:}") String secretKey) {
        this.users = users; this.accounts = accounts;
        this.client = builder.baseUrl(baseUrl).build(); this.secretKey = secretKey;
    }

    @Transactional
    public VirtualAccountResponse create(String email, String idempotencyKey, CreateVirtualAccountRequest request) {
        requireConfigured();
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 160) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Idempotency-Key is required.");
        }
        if (request.amountMinor() < 100 || request.amountMinor() % 100 != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Dynamic NGN virtual accounts require a whole-naira amount of at least ₦1.");
        }
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        String key = idempotencyKey.trim();
        String fingerprint = fingerprint(user.getId(), request.amountMinor());
        var existing = accounts.findByUserIdAndIdempotencyKey(user.getId(), key);
        if (existing.isPresent()) {
            VirtualAccountEntity prior = existing.get();
            if (!prior.getPayloadFingerprint().equals(fingerprint)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This idempotency key was already used with a different amount.");
            }
            return VirtualAccountResponse.from(prior);
        }
        String txRef = "PSVA-" + UUID.randomUUID();
        Map<String, Object> body = Map.of(
                "email", user.getEmail(),
                "amount", request.amountMinor() / 100,
                "currency", "NGN",
                "tx_ref", txRef,
                "expires", 3600,
                "is_permanent", false,
                "narration", "PaySplit account funding"
        );
        try {
            JsonNode response = client.post().uri("/virtual-account-numbers")
                    .header("Authorization", "Bearer " + secretKey)
                    .body(body).retrieve().body(JsonNode.class);
            JsonNode data = response == null ? null : response.path("data");
            String status = response == null ? "" : response.path("status").asText();
            String accountNumber = data == null ? "" : data.path("account_number").asText();
            String bankName = data == null ? "" : data.path("bank_name").asText();
            if (!"success".equalsIgnoreCase(status) || accountNumber.isBlank() || bankName.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Flutterwave did not return virtual account details.");
            }
            VirtualAccountEntity entity = accounts.save(new VirtualAccountEntity(
                    user.getId(), txRef, key, fingerprint, request.amountMinor(),
                    accountNumber, bankName, data.path("flw_ref").asText(null),
                    data.path("expiry_date").asText(null), data.path("note").asText(null)));
            return VirtualAccountResponse.from(entity);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Unable to create a Flutterwave virtual account.", exception);
        }
    }

    @Transactional(readOnly = true)
    public java.util.List<VirtualAccountResponse> list(String email) {
        UUID userId = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)).getId();
        return accounts.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(VirtualAccountResponse::from).toList();
    }

    private void requireConfigured() {
        if (secretKey == null || secretKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Flutterwave is not configured. Set the server-side test secret key.");
        }
    }

    private String fingerprint(UUID userId, long amountMinor) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((userId + ":" + amountMinor + ":NGN:VIRTUAL").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }
}
