package com.paysplit.api.admin;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.beneficiaries.BeneficiaryDataCrypto;
import com.paysplit.api.beneficiaries.BeneficiaryEntity;
import com.paysplit.api.beneficiaries.BeneficiaryRepository;
import com.paysplit.api.rules.AllocationRuleEntity;
import com.paysplit.api.rules.AllocationRuleRepository;
import com.paysplit.api.salary.SalaryScheduleEntity;
import com.paysplit.api.salary.SalaryScheduleRepository;
import com.paysplit.api.kyc.KycSessionEntity;
import com.paysplit.api.payments.VirtualAccountEntity;
import com.paysplit.api.deposits.DepositEntity;
import com.paysplit.api.deposits.AllocationRunEntity;
import com.paysplit.api.deposits.AllocationRunRepository;
import com.paysplit.api.deposits.AllocationEntryEntity;
import com.paysplit.api.deposits.AllocationEntryRepository;
import com.paysplit.api.deposits.DepositRepository;
import com.paysplit.api.deposits.DepositService;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.payments.FlutterwavePaymentService;
import com.paysplit.api.payments.PaymentIntentEntity;
import com.paysplit.api.payments.PaymentIntentRepository;
import com.paysplit.api.payments.PaymentIntentResponse;
import com.paysplit.api.payments.VirtualAccountRepository;
import com.paysplit.api.transfers.TransferRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.wallet.WalletAccountRepository;
import com.paysplit.api.ledger.WalletJournalService;
import com.paysplit.api.wallet.SavingsWalletMetadataEntity;
import com.paysplit.api.wallet.SavingsWalletMetadataRepository;
import com.paysplit.api.wallet.WalletLedgerEntryRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminService {
    private final AppUserRepository users;
    private final KycSessionRepository kyc;
    private final BeneficiaryRepository beneficiaries;
    private final BeneficiaryDataCrypto beneficiaryCrypto;
    private final AllocationRuleRepository allocationRules;
    private final DepositRepository deposits;
    private final TransferRepository transfers;
    private final VirtualAccountRepository virtualAccounts;
    private final WalletAccountRepository wallets;
    private final WalletJournalService walletJournal;
    private final AuditEventService audit;
    private final PaymentIntentRepository paymentIntents;
    private final AllocationRunRepository allocationRuns;
    private final AllocationEntryRepository allocationEntries;
    private final SalaryScheduleRepository salarySchedules;
    private final SavingsWalletMetadataRepository savingsWalletMetadata;
    private final WalletLedgerEntryRepository walletLedger;
    private final FlutterwavePaymentService flutterwave;

    public AdminService(AppUserRepository users, KycSessionRepository kyc,
            DepositRepository deposits, TransferRepository transfers,
            VirtualAccountRepository virtualAccounts, WalletAccountRepository wallets,
            BeneficiaryRepository beneficiaries, BeneficiaryDataCrypto beneficiaryCrypto,
            AllocationRuleRepository allocationRules,
            AuditEventService audit, PaymentIntentRepository paymentIntents,
            AllocationRunRepository allocationRuns, AllocationEntryRepository allocationEntries,
            SalaryScheduleRepository salarySchedules, SavingsWalletMetadataRepository savingsWalletMetadata,
            WalletLedgerEntryRepository walletLedger, FlutterwavePaymentService flutterwave,
            WalletJournalService walletJournal) {
        this.users = users;
        this.kyc = kyc;
        this.beneficiaries = beneficiaries;
        this.beneficiaryCrypto = beneficiaryCrypto;
        this.allocationRules = allocationRules;
        this.deposits = deposits;
        this.transfers = transfers;
        this.virtualAccounts = virtualAccounts;
        this.wallets = wallets;
        this.walletJournal = walletJournal;
        this.audit = audit;
        this.paymentIntents = paymentIntents;
        this.allocationRuns = allocationRuns;
        this.allocationEntries = allocationEntries;
        this.salarySchedules = salarySchedules;
        this.savingsWalletMetadata = savingsWalletMetadata;
        this.walletLedger = walletLedger;
        this.flutterwave = flutterwave;
    }

    @Transactional(readOnly = true)
    public Overview overview(String adminEmail) {
        requireAdmin(adminEmail);
        long total = users.countByRole("USER");
        long approved = kyc.countUsersByLatestStatus("APPROVED");
        long pendingVerification = kyc.countUsersByLatestStatus("NEEDS_REVIEW")
                + kyc.countUsersByLatestStatus("IN_PROGRESS")
                + kyc.countUsersByLatestStatus("PENDING");
        return new Overview(total, approved, Math.max(0, total - approved), pendingVerification,
                deposits.countBySourceAndStatus("FLUTTERWAVE", "SUCCESSFUL"),
                deposits.sumPaidAmountMinor(),
                deposits.countPaidUsers(),
                transfers.countByStatus("PENDING") + transfers.countByStatus("PENDING_REVIEW"),
                transfers.countByStatus("FAILED"));
    }


    @Transactional(readOnly = true)
    public RecentSalaryPaymentPage salaryDeposits(String adminEmail, String query, String status,
            LocalDate from, LocalDate to, int page, int size) {
        requireAdmin(adminEmail);
        validatePage(page, size);
        String term = query == null ? "" : query.trim();
        String filter = status == null ? "" : status.trim().toUpperCase();
        if (term.length() > 120 || (!filter.isBlank()
                && !List.of("SUCCESSFUL", "PENDING", "FAILED", "REVERSED").contains(filter))
                || ((from == null) != (to == null))
                || (from != null && (from.isAfter(to) || from.plusDays(366).isBefore(to)))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid salary transaction search, status or date range.");
        }
        Instant fromInstant = from == null ? null : from.atStartOfDay(ZoneId.of("Africa/Lagos")).toInstant();
        Instant toInstant = to == null ? null : to.plusDays(1).atStartOfDay(ZoneId.of("Africa/Lagos")).toInstant();
        Page<DepositEntity> result = deposits.searchAdminSalaryDeposits(filter, term,
                fromInstant, toInstant, PageRequest.of(page, size));
        List<RecentSalaryPayment> content = result.getContent().stream().map(deposit -> {
            AppUser user = users.findById(deposit.getUserId()).orElse(null);
            return new RecentSalaryPayment(deposit.getId(), deposit.getUserId(),
                    user == null ? "Unknown user" : user.getFullName(),
                    user == null ? "" : user.getEmail(), deposit.getExternalReference(),
                    deposit.getStatus(), deposit.getAmountMinor(), deposit.getCurrency(), deposit.getReceivedAt());
        }).toList();
        return new RecentSalaryPaymentPage(content, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
    public SalaryDepositDetail salaryDepositDetail(String adminEmail, UUID depositId) {
        AppUser adminUser = requireAdmin(adminEmail);
        DepositEntity deposit = deposits.findById(depositId)
                .filter(item -> "FLUTTERWAVE".equalsIgnoreCase(item.getSource()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Salary transaction not found."));
        AppUser user = users.findById(deposit.getUserId()).orElse(null);
        audit.record(adminUser.getId(), "DEPOSIT", deposit.getId(), "ADMIN_SALARY_DEPOSIT_VIEWED",
                Map.of("targetUserId", deposit.getUserId().toString()));
        AllocationRunEntity run = allocationRuns.findByDepositId(deposit.getId()).orElse(null);
        List<AllocationSummary> allocations = run == null ? List.of()
                : allocationEntries.findAllByAllocationRunIdOrderByCreatedAtAsc(run.getId()).stream()
                    .map(entry -> new AllocationSummary(entry.getRuleId(), entry.getDestinationName(),
                            entry.getDestinationType(), entry.getAmountMinor(), entry.getCurrency(),
                            entry.getStatus(), entry.getTransferId())).toList();
        RecentSalaryPayment payment = new RecentSalaryPayment(deposit.getId(), deposit.getUserId(),
                user == null ? "Unknown user" : user.getFullName(),
                user == null ? "" : user.getEmail(), deposit.getExternalReference(),
                deposit.getStatus(), deposit.getAmountMinor(), deposit.getCurrency(), deposit.getReceivedAt());
        return new SalaryDepositDetail(payment, run == null ? 0L : run.getTotalAllocatedMinor(),
                run == null ? deposit.getAmountMinor() : run.getRemainingMinor(),
                run == null ? "NOT_PROCESSED" : run.getStatus(), allocations, skippedRules(deposit.getId()));
    }

    @Transactional(readOnly = true)
    public UserPage users(String adminEmail, String query, String status, int page, int size) {
        requireAdmin(adminEmail);
        validatePage(page, size);
        PageRequest pageable = PageRequest.of(page, size);
        String term = query == null ? "" : query.trim();
        String filter = status == null ? "" : status.trim().toUpperCase();
        if (!filter.isBlank() && !List.of("VERIFIED", "UNVERIFIED").contains(filter)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Status must be VERIFIED or UNVERIFIED.");
        }
        Page<AppUser> result = users.searchAdminDirectory(term, filter, pageable);
        List<UserSummary> content = result.getContent().stream().map(this::summary).toList();
        return new UserPage(content, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
    public UserDetail userDetail(String adminEmail, UUID userId) {
        AppUser adminUser = requireAdmin(adminEmail);
        AppUser user = users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found."));
        audit.record(adminUser.getId(), "USER", userId, "ADMIN_USER_VIEWED",
                Map.of("targetUserId", userId.toString()));
        List<DepositSummary> recentDeposits = deposits.findAllByUserIdOrderByReceivedAtDesc(userId)
                .stream().limit(10)
                .map(d -> new DepositSummary(d.getId(), d.getExternalReference(), d.getAmountMinor(), d.getCurrency(),
                        d.getSource(), d.getStatus(), d.getReceivedAt())).toList();
        List<TransferSummary> recentTransfers = transfers.findAllByUserIdOrderByCreatedAtDesc(userId)
                .stream().limit(10)
                .map(t -> new TransferSummary(t.getId(), t.getAmountMinor(), t.getCurrency(),
                        t.getStatus(), t.getReference(), t.getCreatedAt())).toList();
        List<WalletSummary> walletSummaries = wallets.findAllByUserIdOrderByCreatedAtAsc(userId)
                .stream().map(w -> {
                    SavingsWalletMetadataEntity metadata = savingsWalletMetadata
                            .findByWalletAccountIdAndUserIdAndArchivedFalse(w.getId(), userId).orElse(null);
                    return new WalletSummary(w.getId(), w.getName(), w.getType(), w.getCurrency(),
                            walletJournal.balanceMinor(w), metadata == null ? null : metadata.getCategory(),
                            metadata == null ? null : metadata.getTargetMinor(),
                            metadata == null ? null : metadata.getDescription());
                }).filter(wallet -> !"SAVINGS".equalsIgnoreCase(wallet.type()) || wallet.category() != null)
                .toList();
        List<WalletActivitySummary> walletActivity = walletLedger.findTop100ByUserIdOrderByCreatedAtDesc(userId)
                .stream().limit(20).map(entry -> new WalletActivitySummary(entry.getId(), entry.getReferenceId().toString(),
                        walletSummaries.stream().filter(wallet -> wallet.id().equals(entry.getWalletAccountId()))
                                .map(WalletSummary::name).findFirst().orElse("Wallet"),
                        entry.getEntryType(), entry.getAmountMinor(), entry.getReferenceType(),
                        entry.getDescription(), entry.getCreatedAt())).toList();
        List<com.paysplit.api.rules.AllocationRuleEntity> userRuleEntities =
                allocationRules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(userId);
        SalaryScheduleEntity userSchedule = salarySchedules.findByUserId(userId).orElse(null);
        List<BeneficiarySummary> beneficiarySummaries = beneficiaries.findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId)
                .stream().map(item -> beneficiarySummary(item, userRuleEntities, userSchedule)).toList();
        ZoneId businessZone = ZoneId.of("Africa/Lagos");
        LocalDate monthStartDate = LocalDate.now(businessZone).withDayOfMonth(1);
        Instant monthStart = monthStartDate.atStartOfDay(businessZone).toInstant();
        Instant nextMonthStart = monthStartDate.plusMonths(1).atStartOfDay(businessZone).toInstant();
        List<RuleSummary> ruleSummaries = userRuleEntities.stream()
                .map(rule -> new RuleSummary(rule.getId(), rule.getName(), rule.getType().name(),
                        rule.getValue(), rule.getCurrency(), rule.getPriority(), rule.isEnabled(),
                        rule.getDestinationType(), rule.getDestinationReference(), rule.getCreatedAt(),
                        allocationEntries.sumAutomaticAllocatedForRule(rule.getId(), monthStart, nextMonthStart,
                                List.of("POSTED", "PENDING_TRANSFER", "PROCESSING", "TRANSFER_PENDING",
                                        "PENDING_REVIEW", "TRANSFER_SUCCESSFUL")))).toList();
        VirtualAccountEntity salaryAccount = virtualAccounts
                .findFirstByUserIdAndAccountTypeOrderByCreatedAtDesc(userId, "STATIC").orElse(null);
        SalaryAccountSummary salarySummary = salaryAccount == null ? null : new SalaryAccountSummary(
                salaryAccount.getBankName(), maskAccount(salaryAccount.getAccountNumber()), salaryAccount.getStatus());
        KycSessionEntity latestKyc = kyc.findFirstByUserIdOrderByCreatedAtDesc(userId).orElse(null);
        KycReviewSummary kycReview = latestKyc == null ? null : new KycReviewSummary(
                latestKyc.getReferenceId(), latestKyc.getStatus(), latestKyc.getCompletedAt(),
                latestKyc.getReviewedAt(), latestKyc.getReviewedBy(), latestKyc.getReviewReason(),
                latestKyc.getProviderStatus(), latestKyc.getIdType(), latestKyc.getProviderOverallStatus(),
                latestKyc.getIdentityChecksPassed(),
                latestKyc.getLivenessPassed());
        List<SplitRunSummary> splitRuns = recentDeposits.stream().map(deposit -> {
            AllocationRunEntity run = allocationRuns.findByDepositId(deposit.id()).orElse(null);
            if (run == null) return null;
            List<AllocationSummary> allocations = allocationEntries
                    .findAllByAllocationRunIdOrderByCreatedAtAsc(run.getId()).stream()
                    .map(entry -> new AllocationSummary(entry.getRuleId(), entry.getDestinationName(),
                            entry.getDestinationType(), entry.getAmountMinor(), entry.getCurrency(),
                            entry.getStatus(), entry.getTransferId())).toList();
            return new SplitRunSummary(deposit.id(), deposit.amountMinor(), run.getTotalAllocatedMinor(),
                    run.getRemainingMinor(), run.getStatus(), deposit.receivedAt(), allocations,
                    skippedRules(deposit.id()));
        }).filter(item -> item != null).toList();
        return new UserDetail(summary(user), salarySummary, kycReview, recentDeposits,
                recentTransfers, walletSummaries, walletActivity, beneficiarySummaries, ruleSummaries, splitRuns);
    }


    @Transactional(readOnly = true)
    public WalletActivityPage userWalletActivity(String adminEmail, UUID userId,
            String query, String entryType, int page, int size) {
        requireAdmin(adminEmail);
        if (!users.existsById(userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found.");
        }
        validatePage(page, size);
        String term = query == null ? "" : query.trim();
        String type = entryType == null ? "" : entryType.trim().toUpperCase();
        if (term.length() > 120 || (!type.isBlank() && !List.of("CREDIT", "DEBIT").contains(type))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid wallet activity filter.");
        }
        Page<com.paysplit.api.wallet.WalletLedgerEntryEntity> result = walletLedger.searchAdminUserActivity(
                userId, type, term, PageRequest.of(page, size));
        List<WalletActivitySummary> content = result.getContent().stream().map(entry -> {
            String walletName = wallets.findByIdAndUserId(entry.getWalletAccountId(), userId)
                    .map(account -> account.getName()).orElse("Wallet");
            return new WalletActivitySummary(entry.getId(), entry.getReferenceId().toString(), walletName, entry.getEntryType(),
                    entry.getAmountMinor(), entry.getReferenceType(), entry.getDescription(), entry.getCreatedAt());
        }).toList();
        return new WalletActivityPage(content, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
    public PaymentIntentResponse initiateSalaryPayIn(String adminEmail, UUID targetUserId,
            String idempotencyKey, long amountMinor) {
        AppUser adminUser = requireAdmin(adminEmail);
        users.findById(targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found."));
        String kycStatus = kyc.findFirstByUserIdOrderByCreatedAtDesc(targetUserId)
                .map(session -> session.getStatus()).orElse("NOT_STARTED");
        if (!"APPROVED".equals(kycStatus)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only users with approved KYC are eligible for an administrator salary test pay-in.");
        }
        var salaryAccount = virtualAccounts.findFirstByUserIdAndAccountTypeOrderByCreatedAtDesc(targetUserId, "STATIC")
                .filter(account -> "ACTIVE".equalsIgnoreCase(account.getStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "The selected user does not have an active salary collection account."));
        PaymentIntentResponse created = flutterwave.createAdminSalaryPayIn(adminEmail, targetUserId,
                idempotencyKey, new com.paysplit.api.payments.CreateFlutterwaveCheckoutRequest(amountMinor));
        audit.record(adminUser.getId(), "PAYMENT_INTENT", created.id(), "ADMIN_SALARY_PAYIN_INITIATED",
                Map.of("targetUserId", targetUserId.toString(), "amountMinor", amountMinor,
                        "txRef", created.txRef(), "salaryAccountBank", salaryAccount.getBankName(),
                        "environment", "TEST"));
        return created;
    }

    @Transactional(readOnly = true)
    public PaymentIntentPage paymentOperations(String adminEmail, String status, String query,
            LocalDate from, LocalDate to, int page, int size) {
        requireAdmin(adminEmail);
        validatePage(page, size);
        String term = query == null ? "" : query.trim();
        if (term.length() > 120 || ((from == null) != (to == null))
                || (from != null && (from.isAfter(to) || from.plusDays(366).isBefore(to)))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment search or date range.");
        }
        Instant fromInstant = from == null ? null : from.atStartOfDay(ZoneId.of("Africa/Lagos")).toInstant();
        Instant toInstant = to == null ? null : to.plusDays(1).atStartOfDay(ZoneId.of("Africa/Lagos")).toInstant();
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<PaymentIntentEntity> result = paymentIntents.searchAdmin(
                status == null ? "" : status.trim(), term, fromInstant, toInstant, pageable);
        List<PaymentOperation> content = result.getContent().stream().map(this::paymentOperation).toList();
        return new PaymentIntentPage(content, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }



    @Transactional
    public PaymentIntentResponse verifyAdminSalaryPayIn(String adminEmail, String txRef, long transactionId) {
        requireAdmin(adminEmail);
        PaymentIntentResponse verified = flutterwave.verifyAdminSalaryPayIn(adminEmail, txRef, transactionId);
        audit.record(users.findByEmailIgnoreCase(adminEmail).orElseThrow().getId(),
                "PAYMENT_INTENT", verified.id(), "ADMIN_SALARY_PAYIN_RETURN_VERIFIED",
                Map.of("txRef", txRef, "providerStatus", verified.status()));
        return verified;
    }

    @Transactional(readOnly = true)
    public AdminSalaryPayInPage adminSalaryPayIns(String adminEmail, int page, int size) {
        requireAdmin(adminEmail);
        validatePage(page, size);
        Page<PaymentIntentEntity> result = paymentIntents.findAllByAdminInitiatedByIsNotNullOrderByCreatedAtDesc(
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        List<AdminSalaryPayIn> content = result.getContent().stream().map(intent -> {
            AppUser target = users.findById(intent.getUserId()).orElse(null);
            AppUser initiator = intent.getAdminInitiatedBy() == null ? null
                    : users.findById(intent.getAdminInitiatedBy()).orElse(null);
            DepositEntity deposit = deposits.findByExternalReference(intent.getTxRef()).orElse(null);
            AllocationRunEntity run = deposit == null ? null
                    : allocationRuns.findByDepositId(deposit.getId()).orElse(null);
            List<AllocationSummary> allocations = run == null ? List.of()
                    : allocationEntries.findAllByAllocationRunIdOrderByCreatedAtAsc(run.getId()).stream()
                            .map(entry -> new AllocationSummary(entry.getRuleId(), entry.getDestinationName(),
                                    entry.getDestinationType(), entry.getAmountMinor(), entry.getCurrency(),
                                    entry.getStatus(), entry.getTransferId()))
                            .toList();
            List<SkippedRuleSummary> skippedRules = deposit == null ? List.of() : skippedRules(deposit.getId());
            return new AdminSalaryPayIn(paymentOperation(intent),
                    target == null ? "Unknown user" : target.getFullName(),
                    target == null ? "" : target.getEmail(),
                    initiator == null ? "Unknown administrator" : initiator.getFullName(),
                    initiator == null ? "" : initiator.getEmail(),
                    run == null ? (deposit == null ? "AWAITING_PAYMENT" : "PENDING_SPLIT") : run.getStatus(),
                    run == null ? 0 : run.getTotalAllocatedMinor(),
                    run == null ? intent.getAmountMinor() : run.getRemainingMinor(),
                    allocations, skippedRules);
        }).toList();
        return new AdminSalaryPayInPage(content, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public ReconciliationOverview reconciliationOverview(String adminEmail) {
        requireAdmin(adminEmail);
        List<PaymentIntentEntity> customerIntents = paymentIntents.findAll().stream()
                .filter(intent -> intent.getAdminInitiatedBy() == null).toList();
        long successful = customerIntents.stream()
                .filter(intent -> "SUCCESSFUL".equalsIgnoreCase(intent.getStatus())).count();
        long initiated = customerIntents.stream()
                .filter(intent -> "INITIATED".equalsIgnoreCase(intent.getStatus())).count();
        long failed = customerIntents.stream()
                .filter(intent -> "FAILED".equalsIgnoreCase(intent.getStatus())).count();
        long depositsCount = deposits.countBySourceAndStatus("FLUTTERWAVE", "SUCCESSFUL");
        long missingDeposit = customerIntents.stream()
                .filter(intent -> "SUCCESSFUL".equalsIgnoreCase(intent.getStatus()))
                .filter(intent -> deposits.findBySourceAndExternalReference("FLUTTERWAVE", intent.getTxRef()).isEmpty())
                .count();
        return new ReconciliationOverview(customerIntents.size(), successful, depositsCount,
                missingDeposit, initiated, failed);
    }

    @Transactional
    public PaymentOperation reconcilePayment(String adminEmail, UUID intentId) {
        AppUser adminUser = requireAdmin(adminEmail);
        PaymentIntentEntity intent = paymentIntents.findById(intentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment intent not found."));
        PaymentIntentResponse verified = flutterwave.reconcileForAdmin(intentId);
        DepositEntity deposit = deposits.findByExternalReference(intent.getTxRef()).orElse(null);
        audit.record(adminUser.getId(), "PAYMENT_INTENT", intentId, "ADMIN_PAYMENT_RECONCILED",
                Map.of("txRef", intent.getTxRef(), "providerTransactionId",
                        intent.getProviderTransactionId() == null ? "" : intent.getProviderTransactionId(),
                        "verifiedStatus", verified.status(),
                        "depositLinked", deposit != null));
        PaymentIntentEntity refreshed = paymentIntents.findById(intentId).orElseThrow();
        return paymentOperation(refreshed);
    }


    private List<SkippedRuleSummary> skippedRules(UUID depositId) {
        Object raw = audit.latestDetails("DEPOSIT", depositId).get("skippedRules");
        if (!(raw instanceof List<?> items)) return List.of();
        return items.stream().filter(Map.class::isInstance).map(item -> {
            Map<?, ?> values = (Map<?, ?>) item;
            Object requested = values.get("requestedAmountMinor");
            return new SkippedRuleSummary(
                    values.get("ruleId") == null ? "" : String.valueOf(values.get("ruleId")),
                    values.get("name") == null ? "Unnamed rule" : String.valueOf(values.get("name")),
                    requested instanceof Number number ? number.longValue() : 0L,
                    values.get("reason") == null ? "Not allocated" : String.valueOf(values.get("reason")));
        }).toList();
    }

    private PaymentOperation paymentOperation(PaymentIntentEntity intent) {
        DepositEntity deposit = deposits.findByExternalReference(intent.getTxRef()).orElse(null);
        String reconciliationStatus;
        if (deposit != null && "SUCCESSFUL".equalsIgnoreCase(intent.getStatus())
                && deposit.getAmountMinor() == intent.getAmountMinor()
                && deposit.getCurrency().equalsIgnoreCase(intent.getCurrency())
                && "SUCCESSFUL".equalsIgnoreCase(deposit.getStatus())) {
            reconciliationStatus = "MATCHED";
        } else if ("SUCCESSFUL".equalsIgnoreCase(intent.getStatus()) && deposit == null) {
            reconciliationStatus = "MISSING_DEPOSIT";
        } else if (deposit != null && !"SUCCESSFUL".equalsIgnoreCase(intent.getStatus())) {
            reconciliationStatus = "DEPOSIT_WITHOUT_SUCCESSFUL_INTENT";
        } else if (deposit != null) {
            reconciliationStatus = "AMOUNT_OR_STATUS_MISMATCH";
        } else {
            reconciliationStatus = "AWAITING_PROVIDER_CONFIRMATION";
        }
        return new PaymentOperation(intent.getId(), intent.getUserId(), intent.getTxRef(),
                intent.getAmountMinor(), intent.getCurrency(), intent.getStatus(),
                intent.getProviderTransactionId(),
                intent.getCreatedAt(), intent.getUpdatedAt(), reconciliationStatus,
                deposit == null ? null : deposit.getId(),
                deposit == null ? null : deposit.getAmountMinor(),
                deposit == null ? null : deposit.getStatus(), intent.getAdminInitiatedBy());
    }

    private UserSummary summary(AppUser user) {
        String status = kyc.findFirstByUserIdOrderByCreatedAtDesc(user.getId())
                .map(session -> session.getStatus()).orElse("NOT_STARTED");
        VirtualAccountEntity salaryAccount = virtualAccounts
                .findFirstByUserIdAndAccountTypeOrderByCreatedAtDesc(user.getId(), "STATIC").orElse(null);
        boolean salaryAccountActive = salaryAccount != null && "ACTIVE".equalsIgnoreCase(salaryAccount.getStatus());
        boolean eligible = "APPROVED".equals(status) && salaryAccountActive;
        String reason = eligible ? null : !"APPROVED".equals(status)
                ? "KYC is not approved" : "Salary collection account is not active";
        SalaryScheduleEntity schedule = salarySchedules.findByUserId(user.getId()).orElse(null);
        var userWalletAccounts = wallets.findAllByUserIdOrderByCreatedAtAsc(user.getId());
        long availableBalanceMinor = userWalletAccounts.stream()
                .filter(wallet -> "AVAILABLE".equalsIgnoreCase(wallet.getType()))
                .mapToLong(walletJournal::balanceMinor).sum();
        long savingsBalanceMinor = userWalletAccounts.stream()
                .filter(wallet -> "SAVINGS".equalsIgnoreCase(wallet.getType()))
                .mapToLong(walletJournal::balanceMinor).sum();
        // Count only verified provider salary deposits, including verified admin test pay-ins.
        long totalSalaryPaidMinor = deposits.sumPaidAmountMinorByUserId(user.getId());
        return new UserSummary(user.getId(), user.getFullName(), user.getEmail(),
                user.getCreatedAt(), user.getCountryCode(), user.getPhone(), status,
                virtualAccounts.countByUserId(user.getId()) > 0, eligible, reason,
                salaryAccount == null ? null : salaryAccount.getBankName(),
                salaryAccount == null ? null : maskAccount(salaryAccount.getAccountNumber()),
                salaryAccount == null ? null : salaryAccount.getStatus(),
                availableBalanceMinor, savingsBalanceMinor, totalSalaryPaidMinor,
                schedule == null ? null : schedule.getNextPayDate(),
                schedule == null ? null : schedule.getExpectedAmountMinor());
    }

    private BeneficiarySummary beneficiarySummary(BeneficiaryEntity beneficiary,
            List<com.paysplit.api.rules.AllocationRuleEntity> userRules, SalaryScheduleEntity schedule) {
        String raw = beneficiaryCrypto.decrypt(beneficiary.getAccountNumberEncrypted());
        boolean linkedToRule = userRules.stream().anyMatch(rule -> rule.isEnabled()
                && "BENEFICIARY".equalsIgnoreCase(rule.getDestinationType())
                && beneficiary.getId().toString().equals(rule.getDestinationReference()));
        return new BeneficiarySummary(beneficiary.getId(), beneficiary.getAccountName(),
                beneficiary.getBankName(), maskAccount(raw), beneficiary.getCategory(),
                linkedToRule && schedule != null ? schedule.getNextPayDate() : null,
                beneficiary.getCreatedAt());
    }

    private String maskAccount(String accountNumber) {
        if (accountNumber == null || accountNumber.isBlank()) return "Not available";
        return "••••" + accountNumber.substring(Math.max(0, accountNumber.length() - 4));
    }

    @Transactional(readOnly = true)
    public AdminAccess verifyAccess(String adminEmail) {
        requireAdmin(adminEmail);
        return new AdminAccess(true);
    }

    private AppUser requireAdmin(String email) {
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!"ADMIN".equalsIgnoreCase(user.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access is required.");
        }
        return user;
    }

    private void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Page must be zero or greater and size must be between 1 and 100.");
        }
    }

    public record AdminAccess(boolean allowed) {}
    public record Overview(long totalUsers, long approvedUsers, long unverifiedUsers,
            long pendingVerification, long successfulDeposits, long verifiedSalaryTotalMinor,
            long salaryRecipients, long pendingTransfers, long failedTransfers) {}
    public record UserSummary(UUID id, String fullName, String email, Instant createdAt,
            String countryCode, String phone, String kycStatus, boolean temporaryFundingAccountRecordExists,
            boolean eligibleForAdminPayIn, String eligibilityReason, String salaryAccountBankName,
            String salaryAccountMaskedNumber, String salaryAccountStatus, long availableBalanceMinor,
            long savingsBalanceMinor, long totalSalaryPaidMinor,
            LocalDate expectedSalaryDate, Long expectedSalaryAmountMinor) {}
    public record RecentSalaryPayment(UUID depositId, UUID userId, String userName, String userEmail,
            String payId, String status, long amountMinor, String currency, Instant receivedAt) {}
    public record RecentSalaryPaymentPage(List<RecentSalaryPayment> content, int page, int size,
            long totalElements, int totalPages) {}
    public record SalaryDepositDetail(RecentSalaryPayment payment, long allocatedMinor,
            long remainingMinor, String splitStatus, List<AllocationSummary> allocations,
            List<SkippedRuleSummary> skippedRules) {}
    public record UserPage(List<UserSummary> content, int page, int size,
            long totalElements, int totalPages) {}
    public record DepositSummary(UUID id, String externalReference, long amountMinor, String currency, String source,
            String status, Instant receivedAt) {}
    public record TransferSummary(UUID id, long amountMinor, String currency, String status,
            String reference, Instant createdAt) {}
    public record WalletSummary(UUID id, String name, String type, String currency, long balanceMinor,
            String category, Long targetMinor, String description) {}
    public record WalletActivitySummary(UUID id, String referenceId, String walletName, String entryType, long amountMinor,
            String referenceType, String description, Instant createdAt) {}
    public record WalletActivityPage(List<WalletActivitySummary> content, int page, int size,
            long totalElements, int totalPages) {}
    public record SalaryAccountSummary(String bankName, String maskedAccountNumber, String status) {}
    public record BeneficiarySummary(UUID id, String accountName, String bankName,
            String maskedAccountNumber, String category, LocalDate nextSplitDate, Instant createdAt) {}
    public record RuleSummary(UUID id, String name, String type, long value, String currency,
            int priority, boolean enabled, String destinationType, String destinationReference,
            Instant createdAt, long allocatedThisMonthMinor) {}
    public record KycReviewSummary(String referenceId, String status, Instant completedAt,
            Instant reviewedAt, UUID reviewedBy, String reviewReason, String providerStatus, String idType,
            Boolean providerOverallStatus, Boolean identityChecksPassed,
            Boolean livenessPassed) {}
    public record SplitRunSummary(UUID depositId, long salaryAmountMinor, long allocatedMinor,
            long remainingMinor, String status, Instant createdAt, List<AllocationSummary> allocations,
            List<SkippedRuleSummary> skippedRules) {}
    public record UserDetail(UserSummary user, SalaryAccountSummary salaryAccount, KycReviewSummary kycReview,
            List<DepositSummary> recentDeposits, List<TransferSummary> recentTransfers,
            List<WalletSummary> wallets, List<WalletActivitySummary> walletActivity,
            List<BeneficiarySummary> beneficiaries, List<RuleSummary> rules,
            List<SplitRunSummary> splitRuns) {}
    public record PaymentOperation(UUID id, UUID userId, String txRef, long amountMinor,
            String currency, String status, String providerTransactionId,
            Instant createdAt, Instant updatedAt, String reconciliationStatus,
            UUID linkedDepositId, Long linkedDepositAmountMinor, String linkedDepositStatus,
            UUID adminInitiatedBy) {}
    public record AllocationSummary(UUID ruleId, String destinationName, String destinationType,
            long amountMinor, String currency, String status, UUID transferId) {}
    public record AdminSalaryPayIn(PaymentOperation payment, String targetUserName,
            String targetUserEmail, String initiatedByAdminName, String initiatedByAdminEmail,
            String runStatus, long totalAllocatedMinor, long remainingMinor,
            List<AllocationSummary> allocations, List<SkippedRuleSummary> skippedRules) {}
    public record SkippedRuleSummary(String ruleId, String name, long requestedAmountMinor, String reason) {}
    public record AdminSalaryPayInPage(List<AdminSalaryPayIn> content, int page, int size,
            long totalElements, int totalPages) {}
    public record PaymentIntentPage(List<PaymentOperation> content, int page, int size,
            long totalElements, int totalPages) {}
    public record ReconciliationOverview(long totalPaymentIntents, long successfulIntents,
            long successfulFlutterwaveDeposits, long successfulIntentsMissingDeposit,
            long initiatedIntents, long failedIntents) {}
}
