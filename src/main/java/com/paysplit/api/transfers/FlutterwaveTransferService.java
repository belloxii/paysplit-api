package com.paysplit.api.transfers;

import com.paysplit.api.common.PageResponse;

import com.fasterxml.jackson.databind.JsonNode;
import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.beneficiaries.BeneficiaryDataCrypto;
import com.paysplit.api.beneficiaries.BeneficiaryEntity;
import com.paysplit.api.beneficiaries.BeneficiaryRepository;
import com.paysplit.api.deposits.AllocationEntryRepository;
import com.paysplit.api.deposits.AllocationRunRepository;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.wallet.WalletService;
import com.paysplit.api.notifications.NotificationService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class FlutterwaveTransferService {
    private final AppUserRepository users;
    private final BeneficiaryRepository beneficiaries;
    private final KycSessionRepository kycSessions;
    private final BeneficiaryDataCrypto crypto;
    private final TransferRepository transfers;
    private final AllocationEntryRepository allocationEntries;
    private final AllocationRunRepository allocationRuns;
    private final WalletService wallets;
    private final AuditEventService auditEvents;
    private final NotificationService notifications;
    private final RestClient client;
    private final String secretKey;

    public FlutterwaveTransferService(AppUserRepository users, BeneficiaryRepository beneficiaries,
            KycSessionRepository kycSessions, BeneficiaryDataCrypto crypto,
            TransferRepository transfers, AllocationEntryRepository allocationEntries,
            AllocationRunRepository allocationRuns, WalletService wallets, AuditEventService auditEvents,
            NotificationService notifications,
            RestClient.Builder builder,
            @Value("${app.flutterwave.base-url:https://api.flutterwave.com/v3}") String baseUrl,
            @Value("${app.flutterwave.secret-key:}") String secretKey) {
        this.users = users; this.beneficiaries = beneficiaries; this.kycSessions = kycSessions;
        this.crypto = crypto; this.transfers = transfers; this.allocationEntries = allocationEntries; this.allocationRuns = allocationRuns; this.wallets = wallets;
        this.auditEvents = auditEvents; this.notifications = notifications; this.client = builder.baseUrl(baseUrl).build();
        this.secretKey = secretKey;
    }

    @Transactional
    public TransferResponse create(String email, String idempotencyKey, CreateTransferRequest request) {
        return createInternal(email, idempotencyKey, request, false);
    }

    @Transactional
    public TransferResponse createAllocationPayout(String email, String idempotencyKey,
            CreateTransferRequest request) {
        return createInternal(email, idempotencyKey, request, true);
    }

    private TransferResponse createInternal(String email, String idempotencyKey,
            CreateTransferRequest request, boolean allocationPayout) {
        requireConfigured();
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 160) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Idempotency-Key is required.");
        }
        if (request.amountMinor() < 100 || request.amountMinor() % 100 != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Transfers must be a whole-naira amount of at least ₦1.");
        }
        if (request.narration().length() > 180) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Narration is too long.");
        }
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        String kycStatus = kycSessions.findFirstByUserIdOrderByCreatedAtDesc(user.getId())
                .map(session -> session.getStatus()).orElse("NOT_STARTED");
        if (!"APPROVED".equals(kycStatus)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Complete identity verification before initiating a payout.");
        }
        BeneficiaryEntity beneficiary = beneficiaries.findByIdAndUserIdAndArchivedFalse(request.beneficiaryId(), user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Beneficiary not found."));

        String key = idempotencyKey.trim();
        String fingerprint = fingerprint(user.getId(), request);
        var existing = transfers.findByUserIdAndIdempotencyKey(user.getId(), key);
        if (existing.isPresent()) {
            TransferEntity prior = existing.get();
            if (!prior.getPayloadFingerprint().equals(fingerprint)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This idempotency key was already used with a different transfer payload.");
            }
            return TransferResponse.from(prior);
        }

        String reference = "PST-" + UUID.nameUUIDFromBytes((user.getId() + ":" + key).getBytes(StandardCharsets.UTF_8));
        TransferEntity transfer = transfers.save(new TransferEntity(user.getId(),
                beneficiary.getId(), request.walletAccountId(), request.amountMinor(),
                reference, key, fingerprint, request.narration().trim()));
        wallets.reserveTransfer(user.getId(), request.walletAccountId(), transfer.getId(), request.amountMinor(), allocationPayout);

        try {
            long providerBeneficiaryId = Long.parseLong(beneficiary.getProviderId());
            Map<String, Object> body = Map.of(
                    "account_bank", beneficiary.getBankCode(),
                    "account_number", crypto.decrypt(beneficiary.getAccountNumberEncrypted()),
                    "amount", request.amountMinor() / 100,
                    "currency", "NGN",
                    "beneficiary", providerBeneficiaryId,
                    "beneficiary_name", beneficiary.getAccountName(),
                    "reference", reference,
                    "narration", request.narration().trim()
            );
            JsonNode response = client.post().uri("/transfers")
                    .header("Authorization", "Bearer " + secretKey)
                    .body(body).retrieve().body(JsonNode.class);
            JsonNode data = response == null ? null : response.path("data");
            String providerStatus = data == null ? "" : data.path("status").asText("");
            String providerId = data == null ? "" : data.path("id").asText("");
            String responseStatus = response == null ? "" : response.path("status").asText("");
            String providerMessage = response == null ? "" : response.path("message").asText("");
            String normalizedMessage = providerMessage.toLowerCase(java.util.Locale.ROOT);
            boolean duplicateReference = normalizedMessage.contains("duplicate")
                    || normalizedMessage.contains("already exists")
                    || normalizedMessage.contains("reference has been used");
            if ("failed".equalsIgnoreCase(responseStatus) || "FAILED".equalsIgnoreCase(providerStatus)) {
                if (duplicateReference) {
                    // A retry may be observing an earlier provider acceptance after a local timeout.
                    // Keep the reservation and reconcile; never refund a possibly-paid transfer.
                    transfer.markPendingReview();
                } else {
                    transfer.markFailed(providerId);
                    wallets.refundTransfer(user.getId(), request.walletAccountId(), transfer.getId(), request.amountMinor());
                }
            } else if ("success".equalsIgnoreCase(responseStatus) && !providerId.isBlank()) {
                transfer.markPending(providerId);
            } else {
                // A timeout or ambiguous response must not release funds; reconcile using the unique reference.
                transfer.markPendingReview();
            }
        } catch (RestClientException | NumberFormatException exception) {
            transfer.markPendingReview();
        }
        notifications.create(user.getId(), "TRANSFER", "Bank transfer initiated",
                "Your transfer of NGN " + (request.amountMinor() / 100) + " is " + transfer.getStatus().toLowerCase().replace("_", " ") + ".");
        auditEvents.record(user.getId(), "TRANSFER", transfer.getId(), "TRANSFER_INITIATED",
                Map.of("reference", reference, "amountMinor", request.amountMinor(),
                        "beneficiaryId", beneficiary.getId().toString(), "status", transfer.getStatus()));
        return TransferResponse.from(transfer);
    }

    @Transactional(readOnly = true)
    public PageResponse<TransferResponse> page(String email, LocalDate from, LocalDate to,
            String query, String status, int page, int size) {
        if (page < 0 || size < 1 || size > 100 || ((from == null) != (to == null))
                || (query != null && query.trim().length() > 120)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid transaction page, search or date range.");
        }
        if (from != null && (from.isAfter(to) || to.isAfter(LocalDate.now(ZoneId.of("Africa/Lagos")))
                || from.plusDays(366).isBefore(to))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid date range of no more than 366 days.");
        }
        UUID userId = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)).getId();
        var pageable = PageRequest.of(page, size);
        Instant fromInstant = from == null ? null : from.atStartOfDay(ZoneId.of("Africa/Lagos")).toInstant();
        Instant toInstant = to == null ? null : to.plusDays(1).atStartOfDay(ZoneId.of("Africa/Lagos")).toInstant();
        var result = transfers.searchUserTransfers(userId, status == null ? "" : status.trim(),
                query == null ? "" : query.trim(), fromInstant, toInstant, pageable);
        return PageResponse.from(result.map(TransferResponse::from));
    }

    @Transactional(readOnly = true)
    public java.util.List<TransferResponse> list(String email) {
        UUID userId = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)).getId();
        return transfers.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(TransferResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public java.util.List<TransferResponse> recent(String email, int size) {
        if (size < 1 || size > 20) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Recent transfer size must be between 1 and 20.");
        }
        UUID userId = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)).getId();
        return transfers.findAllByUserIdOrderByCreatedAtDesc(userId,
                org.springframework.data.domain.PageRequest.of(0, size)).getContent()
                .stream().map(TransferResponse::from).toList();
    }

    @Transactional
    public void verifyWebhook(String reference, long transferId) {
        if (reference == null || reference.isBlank() || transferId <= 0) return;
        var found = transfers.findByReference(reference);
        if (found.isEmpty()) return;
        TransferEntity transfer = found.get();
        if ("SUCCESSFUL".equals(transfer.getStatus()) || "FAILED".equals(transfer.getStatus())) {
            updateAllocationEntry(transfer,
                    "SUCCESSFUL".equals(transfer.getStatus()) ? "TRANSFER_SUCCESSFUL" : "TRANSFER_FAILED");
            return;
        }
        requireConfigured();
        try {
            JsonNode response = client.get().uri("/transfers/{id}", transferId)
                    .header("Authorization", "Bearer " + secretKey)
                    .retrieve().body(JsonNode.class);
            JsonNode data = response == null ? null : response.path("data");
            if (data == null || data.isMissingNode()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Flutterwave returned an invalid transfer verification response.");
            }
            String providerReference = data.path("reference").asText("");
            String currency = data.path("currency").asText("");
            String providerStatus = data.path("status").asText("");
            BigDecimal amount = data.path("amount").decimalValue();
            BigDecimal expected = BigDecimal.valueOf(transfer.getAmountMinor(), 2);
            if (!transfer.getReference().equals(providerReference) || !"NGN".equalsIgnoreCase(currency)
                    || amount.compareTo(expected) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Flutterwave transfer details do not match the expected transfer.");
            }
            if ("SUCCESSFUL".equalsIgnoreCase(providerStatus)) {
                transfer.markSuccessful(Long.toString(transferId));
                wallets.settleTransfer(transfer.getId(), transfer.getAmountMinor());
                updateAllocationEntry(transfer, "TRANSFER_SUCCESSFUL");
                notifications.create(transfer.getUserId(), "TRANSFER", "Transfer successful",
                        "Your bank transfer has been confirmed by Flutterwave.");
                auditEvents.record(transfer.getUserId(), "TRANSFER", transfer.getId(), "TRANSFER_SUCCEEDED",
                        Map.of("reference", reference, "amountMinor", transfer.getAmountMinor()));
            } else if ("FAILED".equalsIgnoreCase(providerStatus)) {
                transfer.markFailed(Long.toString(transferId));
                updateAllocationEntry(transfer, "TRANSFER_FAILED");
                wallets.refundTransfer(transfer.getUserId(), transfer.getWalletAccountId(),
                        transfer.getId(), transfer.getAmountMinor());
                notifications.create(transfer.getUserId(), "TRANSFER", "Transfer failed and refunded",
                        "Your bank transfer failed. The reserved amount was returned to your wallet.");
                auditEvents.record(transfer.getUserId(), "TRANSFER", transfer.getId(), "TRANSFER_FAILED_REFUNDED",
                        Map.of("reference", reference, "amountMinor", transfer.getAmountMinor()));
            } else {
                transfer.markPending(Long.toString(transferId));
                updateAllocationEntry(transfer, "TRANSFER_PENDING");
            }
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Unable to verify the Flutterwave transfer.", exception);
        }
    }

    private void updateAllocationEntry(TransferEntity transfer, String status) {
        allocationEntries.findByTransferId(transfer.getId()).ifPresent(entry -> {
            entry.markTransfer(transfer.getId(), status);
            allocationEntries.save(entry);
            allocationRuns.findById(entry.getAllocationRunId()).ifPresent(run -> {
                var runEntries = allocationEntries.findAllByAllocationRunIdOrderByCreatedAtAsc(run.getId());
                boolean unresolved = runEntries.stream().anyMatch(item ->
                        java.util.List.of("PENDING_TRANSFER", "PROCESSING", "BLOCKED_KYC",
                                "TRANSFER_PENDING", "PENDING_REVIEW", "BLOCKED_REVIEW")
                                .contains(item.getStatus()));
                if (!unresolved) {
                    boolean exception = runEntries.stream().anyMatch(item ->
                            "TRANSFER_FAILED".equals(item.getStatus()));
                    if (exception) run.markCompletedWithExceptions();
                    else run.markPosted();
                    allocationRuns.save(run);
                }
            });
        });
    }

    private String fingerprint(UUID userId, CreateTransferRequest request) {
        String value = userId + ":" + request.beneficiaryId() + ":" + request.walletAccountId()
                + ":" + request.amountMinor() + ":" + request.narration().trim();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private void requireConfigured() {
        if (secretKey == null || secretKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Flutterwave is not configured.");
        }
    }
}
