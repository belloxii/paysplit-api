package com.paysplit.api.transfers;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.beneficiaries.BeneficiaryRepository;
import com.paysplit.api.deposits.AllocationEntryEntity;
import com.paysplit.api.deposits.AllocationEntryRepository;
import com.paysplit.api.deposits.AllocationRunEntity;
import com.paysplit.api.deposits.AllocationRunRepository;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.wallet.WalletAccountEntity;
import com.paysplit.api.wallet.WalletAccountRepository;
import com.paysplit.api.notifications.NotificationService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class AllocationPayoutDispatcher {
    private static final Logger log = LoggerFactory.getLogger(AllocationPayoutDispatcher.class);
    private static final List<String> UNRESOLVED = List.of(
            "PENDING_TRANSFER", "PROCESSING", "BLOCKED_KYC", "TRANSFER_PENDING",
            "PENDING_REVIEW", "BLOCKED_REVIEW");

    private final AllocationEntryRepository entries;
    private final AllocationRunRepository runs;
    private final AppUserRepository users;
    private final BeneficiaryRepository beneficiaries;
    private final WalletAccountRepository wallets;
    private final KycSessionRepository kycSessions;
    private final FlutterwaveTransferService transfers;
    private final AllocationPayoutClaimService claims;
    private final AuditEventService auditEvents;
    private final NotificationService notifications;

    public AllocationPayoutDispatcher(AllocationEntryRepository entries,
            AllocationRunRepository runs, AppUserRepository users,
            BeneficiaryRepository beneficiaries, WalletAccountRepository wallets,
            KycSessionRepository kycSessions, FlutterwaveTransferService transfers,
            AllocationPayoutClaimService claims, AuditEventService auditEvents,
            NotificationService notifications) {
        this.entries = entries; this.runs = runs; this.users = users;
        this.beneficiaries = beneficiaries; this.wallets = wallets;
        this.kycSessions = kycSessions; this.transfers = transfers;
        this.claims = claims; this.auditEvents = auditEvents; this.notifications = notifications;
    }

    @Scheduled(fixedDelayString = "${app.payout.dispatch-interval-ms:15000}")
    public void dispatchPendingPayouts() {
        entries.resetStaleProcessing(Instant.now().minus(5, ChronoUnit.MINUTES));
        requeueKycApprovedEntries();
        List<AllocationEntryEntity> pending =
                entries.findTop50ByStatusAndDestinationTypeOrderByCreatedAtAsc(
                        "PENDING_TRANSFER", "BENEFICIARY");
        for (AllocationEntryEntity candidate : pending) {
            if (!claims.claim(candidate.getId())) continue;
            dispatch(candidate.getId());
        }
    }

    private void requeueKycApprovedEntries() {
        List<AllocationEntryEntity> blocked =
                entries.findTop50ByStatusAndDestinationTypeOrderByCreatedAtAsc(
                        "BLOCKED_KYC", "BENEFICIARY");
        for (AllocationEntryEntity entry : blocked) {
            AllocationRunEntity run = runs.findById(entry.getAllocationRunId()).orElse(null);
            if (run == null) continue;
            String status = kycSessions.findFirstByUserIdOrderByCreatedAtDesc(run.getUserId())
                    .map(session -> session.getStatus()).orElse("NOT_STARTED");
            if ("APPROVED".equals(status)) {
                entry.markPendingTransfer();
                entries.save(entry);
            }
        }
    }

    private void dispatch(UUID entryId) {
        AllocationEntryEntity entry = entries.findById(entryId).orElse(null);
        if (entry == null) return;
        AllocationRunEntity run = runs.findById(entry.getAllocationRunId()).orElse(null);
        if (run == null) {
            entry.markBlockedReview();
            entries.save(entry);
            return;
        }
        AppUser user = users.findById(run.getUserId()).orElse(null);
        if (user == null) {
            entry.markBlockedReview();
            entries.save(entry);
            return;
        }

        UUID beneficiaryId;
        try {
            beneficiaryId = UUID.fromString(entry.getDestinationReference());
        } catch (RuntimeException exception) {
            entry.markBlockedReview();
            entries.save(entry);
            auditEvents.record(run.getUserId(), "ALLOCATION_ENTRY", entry.getId(),
                    "BENEFICIARY_PAYOUT_BLOCKED_INVALID_DESTINATION",
                    Map.of("allocationRunId", run.getId().toString()));
            return;
        }

        if (beneficiaries.findByIdAndUserId(beneficiaryId, run.getUserId()).isEmpty()) {
            entry.markBlockedReview();
            entries.save(entry);
            auditEvents.record(run.getUserId(), "ALLOCATION_ENTRY", entry.getId(),
                    "BENEFICIARY_PAYOUT_BLOCKED_BENEFICIARY_NOT_OWNED",
                    Map.of("allocationRunId", run.getId().toString()));
            return;
        }

        WalletAccountEntity payoutHold = wallets.findByUserIdAndName(run.getUserId(), "Pending payouts").orElse(null);
        if (payoutHold == null) {
            entry.markPendingTransfer();
            entries.save(entry);
            return;
        }

        try {
            String narration = "PaySplit salary allocation: " + entry.getDestinationName();
            if (narration.length() > 180) narration = narration.substring(0, 180);
            TransferResponse transfer = transfers.createAllocationPayout(user.getEmail(),
                    "allocation-payout:" + entry.getId(),
                    new CreateTransferRequest(beneficiaryId, payoutHold.getId(),
                            entry.getAmountMinor(), narration));
            String status = switch (transfer.status()) {
                case "SUCCESSFUL" -> "TRANSFER_SUCCESSFUL";
                case "FAILED" -> "TRANSFER_FAILED";
                case "PENDING_REVIEW" -> "PENDING_REVIEW";
                default -> "TRANSFER_PENDING";
            };
            entry.markTransfer(transfer.id(), status);
            entries.save(entry);
            if (transfer.providerTransferId() != null) {
                try {
                    transfers.verifyWebhook(transfer.reference(),
                            Long.parseLong(transfer.providerTransferId()));
                } catch (RuntimeException verificationException) {
                    log.warn("Initial provider verification deferred for allocation entry {}",
                            entry.getId(), verificationException);
                }
            }
            auditEvents.record(run.getUserId(), "ALLOCATION_ENTRY", entry.getId(),
                    "BENEFICIARY_PAYOUT_DISPATCHED",
                    Map.of("transferId", transfer.id().toString(),
                            "amountMinor", entry.getAmountMinor(), "status", transfer.status()));
            refreshRunStatus(run);
        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode().isSameCodeAs(HttpStatus.FORBIDDEN)) {
                entry.markBlockedKyc();
                notifications.create(run.getUserId(), "KYC", "Identity verification required",
                        "A salary payout is waiting in your Available wallet. Complete identity verification to release it.");
            } else if (exception.getStatusCode() == HttpStatus.SERVICE_UNAVAILABLE
                    || exception.getStatusCode().is5xxServerError()) {
                entry.markPendingTransfer();
            } else {
                entry.markBlockedReview();
            }
            entries.save(entry);
            auditEvents.record(run.getUserId(), "ALLOCATION_ENTRY", entry.getId(),
                    "BENEFICIARY_PAYOUT_DISPATCH_ATTEMPT_FAILED",
                    Map.of("httpStatus", exception.getStatusCode().value(),
                            "allocationRunId", run.getId().toString()));
        } catch (RuntimeException exception) {
            log.error("Unable to dispatch allocation payout {}", entry.getId(), exception);
            entry.markPendingTransfer();
            entries.save(entry);
        }
    }

    private void refreshRunStatus(AllocationRunEntity run) {
        List<AllocationEntryEntity> runEntries =
                entries.findAllByAllocationRunIdOrderByCreatedAtAsc(run.getId());
        boolean unresolved = runEntries.stream().anyMatch(item -> UNRESOLVED.contains(item.getStatus()));
        if (!unresolved) {
            boolean exception = runEntries.stream().anyMatch(item ->
                    "TRANSFER_FAILED".equals(item.getStatus()));
            if (exception) run.markCompletedWithExceptions(); else run.markPosted();
            runs.save(run);
        }
    }
}
