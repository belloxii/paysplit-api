package com.paysplit.api.wallet;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.allocation.AllocationCalculator;
import com.paysplit.api.allocation.AllocationPreview;
import com.paysplit.api.allocation.AllocationRuleInput;
import com.paysplit.api.rules.AllocationRuleRepository;
import com.paysplit.api.deposits.AllocationEntryEntity;
import com.paysplit.api.deposits.AllocationEntryRepository;
import com.paysplit.api.deposits.AllocationRunEntity;
import com.paysplit.api.deposits.AllocationRunRepository;
import com.paysplit.api.deposits.DepositEntity;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.ledger.WalletJournalService;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class WalletService {
    private final AppUserRepository users;
    private final WalletAccountRepository accounts;
    private final WalletLedgerEntryRepository ledger;
    private final AuditEventService auditEvents;
    private final AllocationRuleRepository rules;
    private final AllocationCalculator calculator;
    private final ManualAllocationRunRepository manualRuns;
    private final ManualAllocationEntryRepository manualEntries;
    private final AllocationRunRepository allocationRuns;
    private final AllocationEntryRepository allocationEntries;
    private final KycSessionRepository kycSessions;
    private final WalletJournalService journal;

    public WalletService(AppUserRepository users, WalletAccountRepository accounts,
            WalletLedgerEntryRepository ledger, AuditEventService auditEvents,
            AllocationRuleRepository rules, AllocationCalculator calculator,
            ManualAllocationRunRepository manualRuns, ManualAllocationEntryRepository manualEntries) {
        this(users, accounts, ledger, auditEvents, rules, calculator, manualRuns, manualEntries, null, null, null);
    }

    public WalletService(AppUserRepository users, WalletAccountRepository accounts,
            WalletLedgerEntryRepository ledger, AuditEventService auditEvents,
            AllocationRuleRepository rules, AllocationCalculator calculator,
            ManualAllocationRunRepository manualRuns, ManualAllocationEntryRepository manualEntries,
            AllocationRunRepository allocationRuns, AllocationEntryRepository allocationEntries) {
        this(users, accounts, ledger, auditEvents, rules, calculator, manualRuns, manualEntries,
                allocationRuns, allocationEntries, null);
    }

    public WalletService(AppUserRepository users, WalletAccountRepository accounts,
            WalletLedgerEntryRepository ledger, AuditEventService auditEvents,
            AllocationRuleRepository rules, AllocationCalculator calculator,
            ManualAllocationRunRepository manualRuns, ManualAllocationEntryRepository manualEntries,
            AllocationRunRepository allocationRuns, AllocationEntryRepository allocationEntries,
            KycSessionRepository kycSessions) {
        this(users, accounts, ledger, auditEvents, rules, calculator, manualRuns, manualEntries,
                allocationRuns, allocationEntries, kycSessions, null);
    }

    @Autowired
    public WalletService(AppUserRepository users, WalletAccountRepository accounts,
            WalletLedgerEntryRepository ledger, AuditEventService auditEvents,
            AllocationRuleRepository rules, AllocationCalculator calculator,
            ManualAllocationRunRepository manualRuns, ManualAllocationEntryRepository manualEntries,
            AllocationRunRepository allocationRuns, AllocationEntryRepository allocationEntries,
            KycSessionRepository kycSessions, WalletJournalService journal) {
        this.users = users; this.accounts = accounts; this.ledger = ledger; this.auditEvents = auditEvents;
        this.rules = rules; this.calculator = calculator; this.manualRuns = manualRuns;
        this.manualEntries = manualEntries; this.allocationRuns = allocationRuns;
        this.allocationEntries = allocationEntries; this.kycSessions = kycSessions;
        this.journal = journal;
    }

    @Transactional
    public void postVerifiedDeposit(UUID userId, DepositEntity deposit,
            AllocationRunEntity run, List<AllocationEntryEntity> allocations) {
        if (ledger.existsByIdempotencyKey("deposit:" + deposit.getId() + ":available-credit")) return;
        WalletAccountEntity available = account(userId, "Available", "AVAILABLE");
        available.credit(deposit.getAmountMinor());
        ledger.save(new WalletLedgerEntryEntity(userId, available.getId(), "CREDIT",
                deposit.getAmountMinor(), "DEPOSIT", deposit.getId(),
                "deposit:" + deposit.getId() + ":available-credit", "Verified deposit"));
        if (journal != null) journal.postDeposit(deposit, available);

        boolean pendingTransfers = false;
        for (AllocationEntryEntity allocation : allocations) {
            if (allocation.getAmountMinor() <= 0) continue;
            if ("BENEFICIARY".equalsIgnoreCase(allocation.getDestinationType())) {
                WalletAccountEntity payoutHold = account(userId, "Pending payouts", "PAYOUT_HOLD");
                available.debit(allocation.getAmountMinor());
                payoutHold.credit(allocation.getAmountMinor());
                String holdReference = "deposit:" + deposit.getId() + ":allocation:"
                        + allocation.getId() + ":payout-hold";
                ledger.save(new WalletLedgerEntryEntity(userId, available.getId(), "DEBIT",
                        allocation.getAmountMinor(), "ALLOCATION", allocation.getId(),
                        holdReference + ":debit", "Earmark salary funds for beneficiary payout"));
                ledger.save(new WalletLedgerEntryEntity(userId, payoutHold.getId(), "CREDIT",
                        allocation.getAmountMinor(), "ALLOCATION", allocation.getId(),
                        holdReference + ":credit", "Hold funds for beneficiary payout"));
                if (journal != null) journal.move(holdReference, "ALLOCATION", allocation.getId(),
                        available, payoutHold, allocation.getAmountMinor(), "Earmark salary funds for beneficiary payout");
                allocation.markPendingTransfer();
                pendingTransfers = true;
                continue;
            }
            WalletAccountEntity savings;
            if ("WALLET".equalsIgnoreCase(allocation.getDestinationType())) {
                try {
                    savings = accounts.findByIdAndUserId(UUID.fromString(allocation.getDestinationReference()), userId)
                            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Savings wallet not found."));
                } catch (IllegalArgumentException exception) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Savings wallet reference is invalid.", exception);
                }
                if (!"SAVINGS".equalsIgnoreCase(savings.getType()))
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The selected destination is not a savings wallet.");
            } else {
                String name = allocation.getDestinationName() == null ? "Savings" : allocation.getDestinationName().trim();
                if (name.length() > 88) name = name.substring(0, 88);
                savings = account(userId, "Savings · " + name, "SAVINGS");
            }
            available.debit(allocation.getAmountMinor());
            savings.credit(allocation.getAmountMinor());
            ledger.save(new WalletLedgerEntryEntity(userId, available.getId(), "DEBIT",
                    allocation.getAmountMinor(), "ALLOCATION", allocation.getId(),
                    "deposit:" + deposit.getId() + ":allocation:" + allocation.getId() + ":debit",
                    "Move funds into savings allocation"));
            ledger.save(new WalletLedgerEntryEntity(userId, savings.getId(), "CREDIT",
                    allocation.getAmountMinor(), "ALLOCATION", allocation.getId(),
                    "deposit:" + deposit.getId() + ":allocation:" + allocation.getId() + ":credit",
                    "Savings allocation from verified deposit"));
            if (journal != null) journal.move("deposit:" + deposit.getId() + ":allocation:" + allocation.getId(),
                    "ALLOCATION", allocation.getId(), available, savings, allocation.getAmountMinor(),
                    "Savings allocation from verified deposit");
            allocation.markPosted();
        }
        if (pendingTransfers) run.markPendingTransfers(); else run.markPosted();
        auditEvents.record(userId, "WALLET", available.getId(), "VERIFIED_DEPOSIT_POSTED",
                java.util.Map.of("depositId", deposit.getId().toString(),
                        "amountMinor", deposit.getAmountMinor(),
                        "allocatedMinor", run.getTotalAllocatedMinor(),
                        "availableMinor", available.getBalanceMinor()));
    }


    @Transactional
    public void reserveTransfer(UUID userId, UUID walletAccountId, UUID transferId, long amountMinor) {
        reserveTransfer(userId, walletAccountId, transferId, amountMinor, false);
    }

    @Transactional
    public void reserveTransfer(UUID userId, UUID walletAccountId, UUID transferId,
            long amountMinor, boolean allocationPayout) {
        if (ledger.existsByIdempotencyKey("transfer:" + transferId + ":reserve")) return;
        WalletAccountEntity account = accounts.findByIdAndUserId(walletAccountId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Wallet account not found."));
        boolean payoutHold = "PAYOUT_HOLD".equalsIgnoreCase(account.getType());
        if (payoutHold != allocationPayout) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    payoutHold ? "Pending salary payouts cannot be used for manual transfers."
                            : "Automated salary payouts must use the pending-payouts wallet.");
        }
        long availableMinor = journal == null ? account.getBalanceMinor() : journal.balanceMinor(account);
        if (amountMinor > availableMinor) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient wallet balance.");
        }
        try {
            account.debit(amountMinor);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient wallet balance.", exception);
        }
        ledger.save(new WalletLedgerEntryEntity(userId, account.getId(), "DEBIT",
                amountMinor, "TRANSFER", transferId, "transfer:" + transferId + ":reserve",
                "Reserve funds for bank transfer"));
        if (journal != null) journal.reserveTransfer(transferId, account, amountMinor);
    }

    @Transactional
    public void refundTransfer(UUID userId, UUID walletAccountId, UUID transferId, long amountMinor) {
        if (ledger.existsByIdempotencyKey("transfer:" + transferId + ":refund")) return;
        WalletAccountEntity source = accounts.findByIdAndUserId(walletAccountId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Wallet account not found."));
        WalletAccountEntity refundTarget = "PAYOUT_HOLD".equalsIgnoreCase(source.getType())
                ? account(userId, "Available", "AVAILABLE") : source;
        refundTarget.credit(amountMinor);
        ledger.save(new WalletLedgerEntryEntity(userId, refundTarget.getId(), "CREDIT",
                amountMinor, "TRANSFER", transferId, "transfer:" + transferId + ":refund",
                "Refund failed bank transfer to " + refundTarget.getName()));
        if (journal != null) journal.refundTransfer(transferId, refundTarget, amountMinor);
    }


    @Transactional
    public ManualAllocationResponse executeManualAllocation(String email, String idempotencyKey,
            ManualAllocationRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 160) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Idempotency-Key is required.");
        }
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        requireKycApproved(user.getId());
        String key = idempotencyKey.trim();
        String fingerprint = manualFingerprint(user.getId(), request.amountMinor());
        var existing = manualRuns.findByUserIdAndIdempotencyKey(user.getId(), key);
        if (existing.isPresent()) {
            ManualAllocationRunEntity prior = existing.get();
            if (!prior.getPayloadFingerprint().equals(fingerprint)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This idempotency key was already used with a different allocation amount.");
            }
            return ManualAllocationResponse.from(prior,
                    manualEntries.findAllByRunIdOrderByCreatedAtAsc(prior.getId()));
        }
        WalletAccountEntity available = accounts.findByUserIdAndName(user.getId(), "Available")
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "There are no verified funds available to allocate."));
        long availableMinor = journal == null ? available.getBalanceMinor() : journal.balanceMinor(available);
        if (request.amountMinor() > availableMinor) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The requested allocation exceeds the available wallet balance.");
        }
        var userRules = rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(user.getId());
        var inputs = userRules.stream()
                .map(rule -> new AllocationRuleInput(rule.getId().toString(), rule.getName(),
                        rule.getType(), rule.getValue(), rule.getPriority(), rule.isEnabled(), rule.getDestinationType(), rule.getDestinationReference())).toList();
        AllocationPreview preview;
        try { preview = calculator.preview(request.amountMinor(), inputs); }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, exception.getMessage(), exception);
        }
        if (preview.totalAllocatedMinor() <= 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Create at least one enabled allocation rule before running a manual split.");
        }
        boolean hasBeneficiaryPayouts = preview.allocations().stream()
                .anyMatch(line -> "BENEFICIARY".equalsIgnoreCase(line.destinationType()));
        if (hasBeneficiaryPayouts && (allocationRuns == null || allocationEntries == null)) {
            throw new IllegalStateException("Manual payout dispatch is not configured.");
        }
        ManualAllocationRunEntity run = manualRuns.save(new ManualAllocationRunEntity(
                user.getId(), available.getId(), request.amountMinor(), preview.totalAllocatedMinor(),
                preview.remainingMinor(), key, fingerprint));
        AllocationRunEntity payoutRun = hasBeneficiaryPayouts
                ? allocationRuns.save(new AllocationRunEntity(null, user.getId(),
                        preview.totalAllocatedMinor(), preview.remainingMinor(), "PENDING_TRANSFERS"))
                : null;
        java.util.List<ManualAllocationEntryEntity> created = new java.util.ArrayList<>();
        for (var line : preview.allocations()) {
            if (line.amountMinor() <= 0) continue;
            String destination = line.name() == null ? "Savings" : line.name().trim();
            if (destination.length() > 88) destination = destination.substring(0, 88);
            if ("BENEFICIARY".equalsIgnoreCase(line.destinationType())) {
                WalletAccountEntity payoutHold = account(user.getId(), "Pending payouts", "PAYOUT_HOLD");
                available.debit(line.amountMinor());
                payoutHold.credit(line.amountMinor());
                UUID ruleId = UUID.fromString(line.ruleId());
                AllocationEntryEntity payout = allocationEntries.save(new AllocationEntryEntity(
                        payoutRun.getId(), ruleId, destination, line.amountMinor(), "NGN",
                        "BENEFICIARY", line.destinationReference(), "PENDING_TRANSFER"));
                ManualAllocationEntryEntity entry = manualEntries.save(new ManualAllocationEntryEntity(
                        run.getId(), ruleId, destination, line.amountMinor(), "PENDING_TRANSFER"));
                created.add(entry);
                String reference = "manual-payout:" + payout.getId();
                ledger.save(new WalletLedgerEntryEntity(user.getId(), available.getId(), "DEBIT",
                        line.amountMinor(), "ALLOCATION", payout.getId(), reference + ":debit",
                        "Earmark manual allocation for beneficiary payout"));
                ledger.save(new WalletLedgerEntryEntity(user.getId(), payoutHold.getId(), "CREDIT",
                        line.amountMinor(), "ALLOCATION", payout.getId(), reference + ":credit",
                        "Hold funds for manual beneficiary payout"));
                if (journal != null) journal.move(reference, "MANUAL_ALLOCATION", payout.getId(),
                        available, payoutHold, line.amountMinor(), "Hold funds for manual beneficiary payout");
                continue;
            }
            WalletAccountEntity savings;
            if ("WALLET".equalsIgnoreCase(line.destinationType())) {
                try {
                    savings = accounts.findByIdAndUserId(UUID.fromString(line.destinationReference()), user.getId())
                            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Savings wallet not found."));
                } catch (IllegalArgumentException exception) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Savings wallet reference is invalid.", exception);
                }
                if (!"SAVINGS".equalsIgnoreCase(savings.getType()))
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The selected destination is not a savings wallet.");
            } else {
                savings = account(user.getId(), "Savings · " + destination, "SAVINGS");
            }
            available.debit(line.amountMinor());
            savings.credit(line.amountMinor());
            ManualAllocationEntryEntity entry = manualEntries.save(new ManualAllocationEntryEntity(
                    run.getId(), UUID.fromString(line.ruleId()), destination, line.amountMinor()));
            created.add(entry);
            ledger.save(new WalletLedgerEntryEntity(user.getId(), available.getId(), "DEBIT",
                    line.amountMinor(), "MANUAL_ALLOCATION", run.getId(),
                    "manual:" + run.getId() + ":" + entry.getId() + ":debit",
                    "Manual allocation to savings"));
            ledger.save(new WalletLedgerEntryEntity(user.getId(), savings.getId(), "CREDIT",
                    line.amountMinor(), "MANUAL_ALLOCATION", run.getId(),
                    "manual:" + run.getId() + ":" + entry.getId() + ":credit",
                    "Manual savings allocation"));
            if (journal != null) journal.move("manual:" + run.getId() + ":" + entry.getId(),
                    "MANUAL_ALLOCATION", run.getId(), available, savings, line.amountMinor(),
                    "Manual savings allocation");
        }
        if (hasBeneficiaryPayouts) {
            run.markPendingTransfers();
            manualRuns.save(run);
        }
        auditEvents.record(user.getId(), "WALLET", available.getId(), "MANUAL_ALLOCATION_POSTED",
                java.util.Map.of("runId", run.getId().toString(),
                        "amountMinor", request.amountMinor(),
                        "allocatedMinor", run.getTotalAllocatedMinor(),
                        "remainingMinor", run.getRemainingMinor(),
                        "beneficiaryPayoutsQueued", hasBeneficiaryPayouts));
        return ManualAllocationResponse.from(run, created);
    }

    @Transactional
    public void settleTransfer(UUID transferId, long amountMinor) {
        if (journal != null) journal.settleTransfer(transferId, amountMinor);
    }

    @Transactional(readOnly = true)
    public List<WalletAccountResponse> list(String email) {
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return accounts.findAllByUserIdOrderByCreatedAtAsc(user.getId()).stream()
                .map(account -> new WalletAccountResponse(account.getId(), account.getName(), account.getType(),
                        account.getCurrency(), journal == null ? account.getBalanceMinor() : journal.balanceMinor(account),
                        account.getCreatedAt()))
                .toList();
    }


    private String manualFingerprint(UUID userId, long amountMinor) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest((userId + ":" + amountMinor).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private WalletAccountEntity account(UUID userId, String name, String type) {
        return accounts.findByUserIdAndName(userId, name)
                .orElseGet(() -> accounts.save(new WalletAccountEntity(userId, name, type)));
    }
    private void requireKycApproved(UUID userId) {
        boolean approved = kycSessions != null && kycSessions.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .map(session -> "APPROVED".equalsIgnoreCase(session.getStatus())).orElse(false);
        if (!approved) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Complete identity verification before executing a split.");
        }
    }

}
