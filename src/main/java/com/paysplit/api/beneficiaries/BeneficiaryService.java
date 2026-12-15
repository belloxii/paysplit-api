package com.paysplit.api.beneficiaries;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.deposits.AllocationEntryRepository;
import com.paysplit.api.common.PageResponse;
import com.paysplit.api.rules.AllocationRuleEntity;
import com.paysplit.api.rules.AllocationRuleRepository;
import com.paysplit.api.transfers.TransferResponse;
import com.paysplit.api.transfers.TransferRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpStatusCodeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BeneficiaryService {
    private static final Logger log = LoggerFactory.getLogger(BeneficiaryService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final AppUserRepository users;
    private final BeneficiaryRepository beneficiaries;
    private final BeneficiaryDataCrypto crypto;
    private final AuditEventService auditEvents;
    private final AllocationRuleRepository rules;
    private final TransferRepository transfers;
    private final AllocationEntryRepository allocationEntries;
    private final RestClient client;
    private final String secretKey;

    public BeneficiaryService(AppUserRepository users, BeneficiaryRepository beneficiaries,
            BeneficiaryDataCrypto crypto, AuditEventService auditEvents,
            AllocationRuleRepository rules, TransferRepository transfers,
            AllocationEntryRepository allocationEntries, RestClient.Builder builder,
            @Value("${app.flutterwave.base-url:https://api.flutterwave.com/v3}") String baseUrl,
            @Value("${app.flutterwave.secret-key:}") String secretKey) {
        this.users = users; this.beneficiaries = beneficiaries; this.crypto = crypto;
        this.auditEvents = auditEvents; this.rules = rules; this.transfers = transfers;
        this.allocationEntries = allocationEntries;
        this.client = builder.baseUrl(baseUrl).build(); this.secretKey = secretKey;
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
        } catch (HttpStatusCodeException exception) {
            int providerStatus = exception.getStatusCode().value();
            log.warn("Flutterwave bank-list request failed with HTTP status {}.", providerStatus);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Flutterwave could not provide the Nigerian bank list (provider HTTP " + providerStatus + "). Retry shortly.", exception);
        } catch (RestClientException exception) {
            log.warn("Flutterwave bank-list request could not be completed.", exception);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "PaySplit could not retrieve Nigerian bank details from Flutterwave. Check the backend network and retry.", exception);
        }
    }

    public ResolveBeneficiaryResponse resolve(String email, ResolveBeneficiaryRequest request) {
        requireConfigured();
        users.findByEmailIgnoreCase(email).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return resolveAccount(request);
    }

    /**
     * Beneficiary details are configuration, not money movement. The PRD permits
     * users to prepare destinations before KYC; payout execution remains KYC-gated
     * by the transfer service.
     */
    @Transactional
    public BeneficiaryResponse create(String email, ResolveBeneficiaryRequest request) {
        requireConfigured();
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        ResolveBeneficiaryResponse resolved = resolveAccount(request);
        String hash = crypto.hash(user.getId() + ":" + resolved.bankCode() + ":" + resolved.accountNumber());
        var existing = beneficiaries.findByUserIdAndAccountHash(user.getId(), hash);
        if (existing.isPresent()) {
            BeneficiaryEntity prior = existing.get();
            if (prior.isArchived()) {
                prior.restore();
                prior.updateDetails(request.category(), request.narration());
                auditEvents.record(user.getId(), "BENEFICIARY", prior.getId(), "BENEFICIARY_RESTORED",
                        Map.of("bankCode", prior.getBankCode()));
            }
            return response(prior);
        }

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
                String providerMessage = providerResponse == null ? "" : safeProviderMessage(
                        providerResponse.path("message").asText(""));
                log.warn("Flutterwave beneficiary creation returned an unexpected response (status={}, providerIdPresent={}, message={}).",
                        status.isBlank() ? "[missing]" : status, !providerId.isBlank(),
                        providerMessage.isBlank() ? "[no provider message]" : providerMessage);
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Flutterwave did not confirm beneficiary creation. Check the backend logs and retry.");
            }
            BeneficiaryEntity entity = beneficiaries.save(new BeneficiaryEntity(user.getId(),
                    providerId, resolved.bankCode(), resolved.bankName(), resolved.accountName(),
                    hash, crypto.encrypt(resolved.accountNumber()), request.category(), request.narration()));
            auditEvents.record(user.getId(), "BENEFICIARY", entity.getId(), "BENEFICIARY_CREATED",
                    Map.of("provider", "FLUTTERWAVE", "providerId", providerId,
                            "bankCode", resolved.bankCode(), "category", entity.getCategory()));
            return response(entity);
        } catch (HttpStatusCodeException exception) {
            int providerStatus = exception.getStatusCode().value();
            String providerDetail = providerErrorDetail(exception.getResponseBodyAsString());
            log.warn("Flutterwave beneficiary creation failed with HTTP status {}.{}",
                    providerStatus, providerDetail.isBlank() ? "" : providerDetail);
            if (providerStatus == 400 || providerStatus == 404 || providerStatus == 422) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Flutterwave rejected the beneficiary details or registration request." + providerDetail,
                        exception);
            }
            if (providerStatus == 401 || providerStatus == 403) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Flutterwave rejected the backend API credentials. Check the configured secret key and environment."
                                + providerDetail, exception);
            }
            if (providerStatus == 429) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Flutterwave is rate-limiting beneficiary registration. Wait briefly and retry.", exception);
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Flutterwave could not register the beneficiary (provider HTTP " + providerStatus + "). Retry shortly."
                            + providerDetail, exception);
        } catch (RestClientException exception) {
            log.warn("Flutterwave beneficiary registration request could not be completed ({}).",
                    exception.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "PaySplit could not complete beneficiary registration with Flutterwave. Check backend connectivity and retry.",
                    exception);
        }
    }

    @Transactional(readOnly = true)
    public List<BeneficiaryResponse> list(String email) {
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return beneficiaries.findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(user.getId()).stream()
                .map(this::response).toList();
    }

    @Transactional(readOnly = true)
    public BeneficiaryDetail detail(String email, UUID beneficiaryId) {
        AppUser user = requireUser(email);
        BeneficiaryEntity beneficiary = findOwned(beneficiaryId, user.getId());
        AllocationRuleEntity rule = rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(user.getId()).stream()
                .filter(item -> "BENEFICIARY".equalsIgnoreCase(item.getDestinationType())
                        && beneficiaryId.toString().equals(item.getDestinationReference()))
                .findFirst().orElse(null);
        LinkedRule linkedRule = rule == null ? null : new LinkedRule(rule.getId(), rule.getName(),
                rule.getType().name(), rule.getValue(), rule.getCurrency(), rule.getPriority(), rule.isEnabled());
        return new BeneficiaryDetail(response(beneficiary), linkedRule);
    }

    @Transactional(readOnly = true)
    public PageResponse<TransferResponse> transferHistory(String email, UUID beneficiaryId, int page, int size) {
        if (page < 0 || size < 1 || size > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page must be zero or greater and size must be between 1 and 50.");
        }
        AppUser user = requireUser(email);
        findOwned(beneficiaryId, user.getId());
        var result = transfers.findAllByUserIdAndBeneficiaryIdOrderByCreatedAtDesc(
                user.getId(), beneficiaryId, PageRequest.of(page, size));
        return PageResponse.from(result.map(TransferResponse::from));
    }

    @Transactional
    public BeneficiaryResponse update(String email, UUID beneficiaryId, BeneficiaryUpdateRequest request) {
        AppUser user = requireUser(email);
        BeneficiaryEntity beneficiary = findOwned(beneficiaryId, user.getId());
        if (beneficiary.isArchived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An archived beneficiary cannot be edited.");
        }
        beneficiary.updateDetails(request.category(), request.narration());
        auditEvents.record(user.getId(), "BENEFICIARY", beneficiaryId, "BENEFICIARY_UPDATED",
                Map.of("category", beneficiary.getCategory()));
        return response(beneficiary);
    }

    @Transactional
    public void archive(String email, UUID beneficiaryId) {
        AppUser user = requireUser(email);
        BeneficiaryEntity beneficiary = findOwned(beneficiaryId, user.getId());
        if (beneficiary.isArchived()) return;
        boolean linkedRule = rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(user.getId()).stream()
                .anyMatch(rule -> "BENEFICIARY".equalsIgnoreCase(rule.getDestinationType())
                        && beneficiaryId.toString().equals(rule.getDestinationReference()));
        if (linkedRule) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Delete or reconfigure the linked split rule before removing this beneficiary.");
        }
        if (transfers.existsByUserIdAndBeneficiaryIdAndStatusIn(user.getId(), beneficiaryId,
                List.of("INITIATED", "PENDING", "PENDING_REVIEW"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This beneficiary has a pending transfer. Wait for reconciliation before removing it.");
        }
        if (allocationEntries.existsByDestinationTypeAndDestinationReferenceAndStatusIn(
                "BENEFICIARY", beneficiaryId.toString(), List.of("PLANNED", "PENDING_TRANSFER", "PROCESSING"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This beneficiary has a queued split payout. Wait for it to finish before removing it.");
        }
        beneficiary.archive();
        auditEvents.record(user.getId(), "BENEFICIARY", beneficiaryId, "BENEFICIARY_ARCHIVED",
                Map.of("bankCode", beneficiary.getBankCode(), "historicalTransfersRetained", true));
    }

    private String providerErrorDetail(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) return "";
        try {
            JsonNode body = JSON.readTree(responseBody);
            String message = safeProviderMessage(body.path("message").asText(""));
            return message.isBlank() ? "" : " Flutterwave: " + message;
        } catch (Exception ignored) {
            return "";
        }
    }

    private String safeProviderMessage(String message) {
        if (message == null || message.isBlank()) return "";
        String sanitized = message.replaceAll("\\b\\d{10,16}\\b", "[redacted]")
                .replaceAll("[\\r\\n\\t]+", " ").trim();
        return sanitized.length() > 240 ? sanitized.substring(0, 240) : sanitized;
    }

    private BeneficiaryEntity findOwned(UUID id, UUID userId) {
        return beneficiaries.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Beneficiary not found."));
    }

    private ResolveBeneficiaryResponse resolveAccount(ResolveBeneficiaryRequest request) {
        if (request.accountNumber() == null || !request.accountNumber().matches("^[0-9]{10}$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid 10-digit Nigerian account number.");
        }
        JsonNode response;
        try {
            response = client.post().uri("/accounts/resolve")
                    .header("Authorization", "Bearer " + secretKey)
                    .body(Map.of("account_number", request.accountNumber(), "account_bank", request.bankCode()))
                    .retrieve().body(JsonNode.class);
        } catch (HttpStatusCodeException exception) {
            int providerStatus = exception.getStatusCode().value();
            String providerDetail = providerErrorDetail(exception.getResponseBodyAsString());
            log.warn("Flutterwave account resolution failed with HTTP status {}.", providerStatus);
            if (providerStatus == 400 || providerStatus == 404 || providerStatus == 422) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Flutterwave rejected the bank or account details. Confirm the selected bank and 10-digit account number."
                                + providerDetail, exception);
            }
            if (providerStatus == 401 || providerStatus == 403) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Flutterwave rejected the backend API credentials. Check the configured secret key and environment." + providerDetail, exception);
            }
            if (providerStatus == 429) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Flutterwave is rate-limiting account verification. Wait briefly and retry.", exception);
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Flutterwave account verification is temporarily unavailable (provider HTTP " + providerStatus + "). Retry shortly." + providerDetail, exception);
        } catch (RestClientException exception) {
            log.warn("Flutterwave account resolution request could not be completed.", exception);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "PaySplit could not reach Flutterwave to verify this account. Check the backend network and retry.", exception);
        }

        JsonNode data = response == null ? null : response.path("data");
        String status = response == null ? "" : response.path("status").asText();
        String name = data == null ? "" : data.path("account_name").asText("");
        if (!"success".equalsIgnoreCase(status) || name.isBlank()) {
            String providerMessage = response == null ? "" : safeProviderMessage(response.path("message").asText(""));
            String detail = providerMessage.isBlank() ? "" : " Flutterwave: " + providerMessage;
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Flutterwave did not return a verified account name. Check the bank and account number." + detail);
        }
        String bankName = banks().stream().filter(bank -> bank.code().equals(request.bankCode()))
                .map(BankResponse::name).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported bank code."));
        return new ResolveBeneficiaryResponse(request.bankCode(), bankName, request.accountNumber(), name);
    }

    private BeneficiaryResponse response(BeneficiaryEntity entity) {
        String accountNumber = crypto.decrypt(entity.getAccountNumberEncrypted());
        return BeneficiaryResponse.from(entity, "••••••" + accountNumber.substring(Math.max(0, accountNumber.length() - 4)));
    }

    private AppUser requireUser(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private void requireConfigured() {
        if (secretKey == null || secretKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Flutterwave is not configured.");
        }
    }

    public record BeneficiaryDetail(BeneficiaryResponse beneficiary, LinkedRule linkedRule) {}
    public record LinkedRule(UUID id, String name, String type, long value, String currency,
            int priority, boolean enabled) {}
}
