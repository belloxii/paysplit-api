package com.paysplit.api.payments;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.beneficiaries.BeneficiaryDataCrypto;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class FlutterwaveVirtualAccountService {
    private final AppUserRepository users;
    private final VirtualAccountRepository accounts;
    private final KycSessionRepository kycSessions;
    private final BeneficiaryDataCrypto dataCrypto;
    private final RestClient client;
    private final String secretKey;

    public FlutterwaveVirtualAccountService(AppUserRepository users, VirtualAccountRepository accounts,
            KycSessionRepository kycSessions, BeneficiaryDataCrypto dataCrypto, RestClient.Builder builder,
            @Value("${app.flutterwave.base-url:https://api.flutterwave.com/v3}") String baseUrl,
            @Value("${app.flutterwave.secret-key:}") String secretKey) {
        this.users = users; this.accounts = accounts; this.kycSessions = kycSessions; this.dataCrypto = dataCrypto;
        this.client = builder.baseUrl(baseUrl).build(); this.secretKey = secretKey;
    }

    @Transactional
    public VirtualAccountResponse create(String email, String idempotencyKey, CreateVirtualAccountRequest request) {
        requireConfigured();
        String key = validateIdempotencyKey(idempotencyKey);
        if (request.amountMinor() < 100 || request.amountMinor() % 100 != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Dynamic NGN virtual accounts require a whole-naira amount of at least ₦1.");
        }
        AppUser user = requireUser(email);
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
                    "Unable to create a Flutterwave virtual account.");
        }
    }

    /**
     * Creates one reusable NGN static account per approved Nigerian customer.
     * The BVN/NIN is sent to Flutterwave over TLS and deliberately never persisted,
     * returned, or included in application error messages.
     */
    @Transactional
    public VirtualAccountResponse createPermanent(String email, String idempotencyKey) {
        requireConfigured();
        String key = validateIdempotencyKey(idempotencyKey);
        AppUser user = users.findByEmailIgnoreCaseForUpdate(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!"NG".equalsIgnoreCase(user.getCountryCode())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Permanent NGN collection accounts are currently available for Nigerian profiles only.");
        }
        var kycSession = kycSessions.findFirstByUserIdOrderByCreatedAtDesc(user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Complete identity verification before creating a permanent collection account."));
        boolean approved = "APPROVED".equals(kycSession.getStatus());
        if (!approved) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Complete and pass identity verification before creating a permanent collection account.");
        }
        String identityType = kycSession.getCapturedIdentityType();
        if (!"NIN".equals(identityType) && !"BVN".equals(identityType)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Your saved identity type is invalid. Return to KYC and select NIN or BVN again.");
        }
        String fingerprint = fingerprint(user.getId(), identityType);
        var byKey = accounts.findByUserIdAndIdempotencyKey(user.getId(), key);
        if (byKey.isPresent()) {
            VirtualAccountEntity prior = byKey.get();
            if (!prior.getPayloadFingerprint().equals(fingerprint)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This idempotency key was already used for a different account request.");
            }
            return VirtualAccountResponse.from(prior);
        }
        var existingStatic = accounts.findFirstByUserIdAndAccountTypeOrderByCreatedAtDesc(user.getId(), "STATIC");
        if (existingStatic.isPresent()) return VirtualAccountResponse.from(existingStatic.get());

        if (!kycSession.hasIdentityConsent() || kycSession.getEncryptedIdentityNumber() == null || kycSession.getEncryptedIdentityNumber().isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Your identity consent or securely stored identity number is unavailable. Please complete identity verification again.");
        }
        if (Boolean.FALSE.equals(kycSession.getIdentityMatchesDojah())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "The identity number entered in PaySplit did not match the identity number returned by Dojah. Contact support before generating an account.");
        }
        if (user.getPhone() == null || user.getPhone().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Add a phone number to your profile before creating a collection account.");
        }
        String identityNumber = dataCrypto.decrypt(kycSession.getEncryptedIdentityNumber());
        if (identityNumber == null || !identityNumber.matches("[0-9]{11}")) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "The saved " + identityType + " must contain exactly 11 digits. Return to KYC and capture it again.");
        }

        String[] nameParts = user.getFullName().trim().split("\\s+", 2);
        if (nameParts.length < 2 || nameParts[0].isBlank() || nameParts[1].isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Add your first and last name to your profile before creating a collection account.");
        }

        String stableReference = user.getId().toString();
        String txRef = "PSSTATIC-" + UUID.nameUUIDFromBytes(stableReference.getBytes(StandardCharsets.UTF_8));
        Map<String, Object> body = new HashMap<>();
        body.put("email", user.getEmail());
        body.put("firstname", nameParts[0]);
        body.put("lastname", nameParts[1]);
        body.put("phonenumber", user.getPhone());
        body.put("currency", "NGN");
        body.put("tx_ref", txRef);
        body.put("amount", 0);
        body.put("is_permanent", true);
        body.put("narration", "PaySplit salary collection");
        body.put(identityType.toLowerCase(java.util.Locale.ROOT), identityNumber);

        try {
            JsonNode response = client.post().uri("/virtual-account-numbers")
                    .header("Authorization", "Bearer " + secretKey)
                    .body(body).retrieve().body(JsonNode.class);
            JsonNode data = response == null ? null : response.path("data");
            String status = response == null ? "" : response.path("status").asText();
            String accountNumber = data == null ? "" : data.path("account_number").asText();
            String bankName = data == null ? "" : data.path("bank_name").asText();
            String responseCode = data == null ? "" : data.path("response_code").asText();
            if (!"success".equalsIgnoreCase(status) || accountNumber.isBlank()
                    || bankName.isBlank() || (!responseCode.isBlank() && !"02".equals(responseCode))) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Flutterwave did not confirm permanent collection account creation.");
            }
            // A permanent collection account must belong to one PaySplit customer only.
            // Reject a provider response that reuses an account already assigned to another user.
            if (accounts.existsByBankNameIgnoreCaseAndAccountNumber(bankName, accountNumber)) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Flutterwave returned a collection account number already assigned to another customer. No account was saved. Please retry later or contact support.");
            }
            VirtualAccountEntity entity = accounts.save(new VirtualAccountEntity(
                    user.getId(), txRef, key, fingerprint, accountNumber, bankName,
                    data.path("flw_ref").asText(null), data.path("note").asText("Permanent PaySplit collection account")));
            kycSession.clearIdentityAfterProvisioning();
            return VirtualAccountResponse.from(entity);
        } catch (DataIntegrityViolationException exception) {
            // The database unique index closes the race where two requests receive
            // the same provider account number at nearly the same time.
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Flutterwave returned a collection account number already assigned to another customer. No account was saved. Please retry later or contact support.");
        } catch (RestClientResponseException exception) {
            String field = identityType.toLowerCase(java.util.Locale.ROOT);
            String reason = "Flutterwave rejected the " + field + " value. Confirm it is the correct 11-digit " + identityType + ".";
            try {
                JsonNode providerError = new ObjectMapper().readTree(exception.getResponseBodyAsString());
                JsonNode validationErrors = providerError.path("error").path("validation_errors");
                if (validationErrors.isArray()) {
                    for (JsonNode validation : validationErrors) {
                        if (field.equalsIgnoreCase(validation.path("field_name").asText())) {
                            String message = validation.path("message").asText("");
                            if (!message.isBlank()) reason = "Flutterwave rejected the " + field + " value: " + message;
                            break;
                        }
                    }
                } else {
                    String message = providerError.path("message").asText("");
                    if (message.isBlank()) message = providerError.path("error").path("message").asText("");
                    if (!message.isBlank()) reason = "Flutterwave rejected the account request: " + message;
                }
            } catch (Exception ignored) {
                // Never log or expose the raw provider response; it may contain personal data.
            }
            reason = reason.replaceAll("(?<![0-9])[0-9]{11}(?![0-9])", "[redacted]")
                    .replaceAll("[\\r\\n]+", " ").trim();
            if (reason.length() > 240) reason = reason.substring(0, 240);
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, reason);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Unable to reach Flutterwave to create the permanent collection account.");
        }
    }

    @Transactional(readOnly = true)
    public java.util.List<VirtualAccountResponse> list(String email) {
        UUID userId = requireUser(email).getId();
        return accounts.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(VirtualAccountResponse::from).toList();
    }

    private String validateIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 160) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Idempotency-Key is required.");
        }
        return idempotencyKey.trim();
    }

    private void requireConfigured() {
        if (secretKey == null || secretKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Flutterwave is not configured. Set the server-side test secret key.");
        }
    }

    private AppUser requireUser(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private String fingerprint(UUID userId, long amountMinor) {
        return hash(userId + ":" + amountMinor + ":NGN:VIRTUAL");
    }

    private String fingerprint(UUID userId, String identityType) {
        // Do not hash the identifier itself: its low entropy makes a stored hash reversible by guessing.
        return hash(userId + ":STATIC:" + identityType);
    }

    private String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }
}
