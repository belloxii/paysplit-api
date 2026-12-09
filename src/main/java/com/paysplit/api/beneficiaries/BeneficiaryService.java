package com.paysplit.api.beneficiaries;

import com.fasterxml.jackson.databind.JsonNode;
import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BeneficiaryService {
    private final AppUserRepository users;
    private final BeneficiaryRepository beneficiaries;
    private final KycSessionRepository kycSessions;
    private final BeneficiaryDataCrypto crypto;
    private final AuditEventService auditEvents;
    private final RestClient client;
    private final String secretKey;

    public BeneficiaryService(AppUserRepository users, BeneficiaryRepository beneficiaries,
            KycSessionRepository kycSessions, BeneficiaryDataCrypto crypto,
            AuditEventService auditEvents, RestClient.Builder builder,
            @Value("${app.flutterwave.base-url:https://api.flutterwave.com/v3}") String baseUrl,
            @Value("${app.flutterwave.secret-key:}") String secretKey) {
        this.users = users; this.beneficiaries = beneficiaries; this.kycSessions = kycSessions;
        this.crypto = crypto; this.auditEvents = auditEvents; this.client = builder.baseUrl(baseUrl).build();
        this.secretKey = secretKey;
    }

    public List<BankResponse> banks() {
        requireConfigured();
        try {
            JsonNode response = client.get().uri("/banks/NG")
                    .header("Authorization", "Bearer " + secretKey)
                    .retrieve().body(JsonNode.class);
            JsonNode data = response == null ? null : response.path("data");
            List<BankResponse> result = new ArrayList<>();
            if (data != null && data.isArray()) {
                data.forEach(bank -> {
                    String code = bank.path("code").asText("");
                    String name = bank.path("name").asText("");
                    if (!code.isBlank() && !name.isBlank()) result.add(new BankResponse(code, name));
                });
            }
            return result;
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Unable to retrieve Nigerian banks.", exception);
        }
    }

    public ResolveBeneficiaryResponse resolve(String email, ResolveBeneficiaryRequest request) {
        requireConfigured();
        users.findByEmailIgnoreCase(email).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return resolveAccount(request);
    }

    @Transactional
    public BeneficiaryResponse create(String email, ResolveBeneficiaryRequest request) {
        requireConfigured();
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        String kycStatus = kycSessions.findFirstByUserIdOrderByCreatedAtDesc(user.getId())
                .map(session -> session.getStatus()).orElse("NOT_STARTED");
        if (!"APPROVED".equals(kycStatus)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Complete identity verification before adding a bank beneficiary.");
        }

        ResolveBeneficiaryResponse resolved = resolveAccount(request);
        String hash = crypto.hash(user.getId() + ":" + resolved.bankCode() + ":" + resolved.accountNumber());
        var existing = beneficiaries.findByUserIdAndAccountHash(user.getId(), hash);
        if (existing.isPresent()) return response(existing.get());

        try {
            JsonNode providerResponse = client.post().uri("/beneficiaries")
                    .header("Authorization", "Bearer " + secretKey)
                    .body(Map.of("account_bank", resolved.bankCode(),
                            "account_number", resolved.accountNumber(),
                            "beneficiary_name", resolved.accountName(),
                            "currency", "NGN",
                            "bank_name", resolved.bankName()))
                    .retrieve().body(JsonNode.class);
            JsonNode data = providerResponse == null ? null : providerResponse.path("data");
            String status = providerResponse == null ? "" : providerResponse.path("status").asText();
            String providerId = data == null ? "" : data.path("id").asText("");
            if (!"success".equalsIgnoreCase(status) || providerId.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Flutterwave did not create the beneficiary.");
            }
            BeneficiaryEntity entity = beneficiaries.save(new BeneficiaryEntity(user.getId(),
                    providerId, resolved.bankCode(), resolved.bankName(), resolved.accountName(),
                    hash, crypto.encrypt(resolved.accountNumber())));
            auditEvents.record(user.getId(), "BENEFICIARY", entity.getId(), "BENEFICIARY_CREATED",
                    Map.of("provider", "FLUTTERWAVE", "providerId", providerId,
                            "bankCode", resolved.bankCode()));
            return response(entity);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Unable to save the verified beneficiary.", exception);
        }
    }

    @Transactional(readOnly = true)
    public List<BeneficiaryResponse> list(String email) {
        var user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return beneficiaries.findAllByUserIdOrderByCreatedAtDesc(user.getId()).stream()
                .map(this::response).toList();
    }

    private ResolveBeneficiaryResponse resolveAccount(ResolveBeneficiaryRequest request) {
        if (request.accountNumber() == null || !request.accountNumber().matches("^[0-9]{10}$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid 10-digit Nigerian account number.");
        }
        try {
            JsonNode response = client.post().uri("/accounts/resolve")
                    .header("Authorization", "Bearer " + secretKey)
                    .body(Map.of("account_number", request.accountNumber(), "account_bank", request.bankCode()))
                    .retrieve().body(JsonNode.class);
            JsonNode data = response == null ? null : response.path("data");
            String status = response == null ? "" : response.path("status").asText();
            String name = data == null ? "" : data.path("account_name").asText("");
            if (!"success".equalsIgnoreCase(status) || name.isBlank()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "The bank account could not be resolved.");
            }
            String bankName = banks().stream().filter(bank -> bank.code().equals(request.bankCode()))
                    .map(BankResponse::name).findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported bank code."));
            return new ResolveBeneficiaryResponse(request.bankCode(), bankName, request.accountNumber(), name);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Unable to resolve the bank account.", exception);
        }
    }

    private BeneficiaryResponse response(BeneficiaryEntity entity) {
        String encrypted = entity.getAccountNumberEncrypted();
        // Only the last four digits are needed by the UI; the stored value remains encrypted.
        return BeneficiaryResponse.from(entity, "••••••" + encrypted.substring(Math.max(0, encrypted.length() - 4)));
    }

    private void requireConfigured() {
        if (secretKey == null || secretKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Flutterwave is not configured.");
        }
    }
}
