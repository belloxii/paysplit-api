package com.paysplit.api.deposits;

import com.paysplit.api.common.PageResponse;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.allocation.AllocationCalculator;
import com.paysplit.api.allocation.AllocationPreview;
import com.paysplit.api.allocation.AllocationRuleInput;
import com.paysplit.api.rules.AllocationRuleEntity;
import com.paysplit.api.rules.AllocationRuleRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.wallet.WalletService;
import com.paysplit.api.notifications.NotificationService;
import com.paysplit.api.salary.SalaryCycleService;
import com.paysplit.api.kyc.KycSessionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DepositService {

    private final AppUserRepository users;
    private final DepositRepository deposits;
    private final AllocationRuleRepository rules;
    private final AllocationRunRepository runs;
    private final AllocationEntryRepository entries;
    private final AllocationCalculator calculator;
    private final AuditEventService auditEvents;
    private final WalletService walletService;
    private final NotificationService notifications;
    private final SalaryCycleService salaryCycles;
    private final KycSessionRepository kycSessions;

    public DepositService(AppUserRepository users, DepositRepository deposits,
            AllocationRuleRepository rules, AllocationRunRepository runs,
            AllocationEntryRepository entries, AllocationCalculator calculator,
            AuditEventService auditEvents, WalletService walletService,
            NotificationService notifications, SalaryCycleService salaryCycles) {
        this(users, deposits, rules, runs, entries, calculator, auditEvents,
                walletService, notifications, salaryCycles, null);
    }

    @Autowired
    public DepositService(AppUserRepository users, DepositRepository deposits,
            AllocationRuleRepository rules, AllocationRunRepository runs,
            AllocationEntryRepository entries, AllocationCalculator calculator,
            AuditEventService auditEvents, WalletService walletService,
            NotificationService notifications, SalaryCycleService salaryCycles,
            KycSessionRepository kycSessions) {
        this.users = users; this.deposits = deposits; this.rules = rules; this.runs = runs;
        this.entries = entries; this.calculator = calculator; this.auditEvents = auditEvents;
        this.walletService = walletService; this.notifications = notifications;
        this.salaryCycles = salaryCycles; this.kycSessions = kycSessions;
    }

    @Transactional
    public DepositResponse simulate(String email, String idempotencyKey, SimulateDepositRequest request) {
        AppUser user = requireUser(email);
        String key = validateIdempotencyKey(idempotencyKey);
        String fingerprint = fingerprint(user.getId(), request.amountMinor(), request.currency());

        var existing = deposits.findByUserIdAndIdempotencyKey(user.getId(), key);
        if (existing.isPresent()) {
            DepositEntity deposit = existing.get();
            if (!deposit.getPayloadFingerprint().equals(fingerprint)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This idempotency key was already used with a different deposit payload.");
            }
            return toResponse(deposit);
        }

        List<AllocationRuleEntity> userRules =
                rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(user.getId());
        List<AllocationRuleInput> inputs = userRules.stream()
                .map(rule -> new AllocationRuleInput(
                        rule.getId().toString(),
                        rule.getName(),
                        rule.getType(),
                        rule.getValue(),
                        rule.getPriority(),
                        rule.isEnabled(),
                        rule.getDestinationType(),
                        rule.getDestinationReference()
                ))
                .toList();

        AllocationPreview preview;
        try {
            preview = calculator.preview(request.amountMinor(), inputs);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    exception.getMessage(), exception);
        }

        DepositEntity deposit = deposits.save(new DepositEntity(
                user.getId(),
                request.amountMinor(),
                request.currency(),
                key,
                fingerprint
        ));
        AllocationRunEntity run = runs.save(new AllocationRunEntity(
                deposit.getId(),
                user.getId(),
                preview.totalAllocatedMinor(),
                preview.remainingMinor()
        ));

        List<AllocationEntryEntity> newEntries = preview.allocations().stream()
                .map(line -> new AllocationEntryEntity(
                        run.getId(),
                        UUID.fromString(line.ruleId()),
                        line.name(),
                        line.amountMinor(),
                        request.currency(),
                        line.destinationType(),
                        line.destinationReference(),
                        "SIMULATED"
                ))
                .toList();
        entries.saveAll(newEntries);
        auditEvents.record(user.getId(), "DEPOSIT", deposit.getId(), "DEPOSIT_SIMULATED",
                Map.of(
                        "amountMinor", deposit.getAmountMinor(),
                        "currency", deposit.getCurrency(),
                        "totalAllocatedMinor", run.getTotalAllocatedMinor(),
                        "remainingMinor", run.getRemainingMinor(),
                        "skippedRuleCount", preview.skippedRules().size(),
                        "skippedRules", preview.skippedRules().stream().map(skipped -> Map.of(
                                "ruleId", skipped.ruleId(), "name", skipped.name(),
                                "requestedAmountMinor", skipped.requestedAmountMinor(),
                                "reason", skipped.reason())).toList(),
                        "source", deposit.getSource()
                ));

        return toResponse(deposit, run, newEntries);
    }


    @Transactional(readOnly = true)
    public DepositResponse get(String email, UUID depositId) {
        UUID userId = requireUser(email).getId();
        DepositEntity deposit = deposits.findByIdAndUserId(depositId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Deposit not found."));
        return toResponse(deposit);
    }

    @Transactional(readOnly = true)
    public PageResponse<DepositResponse> page(String email, LocalDate from, LocalDate to,
            String query, String status, int page, int size) {
        if (page < 0 || size < 1 || size > 100 || ((from == null) != (to == null))
                || (query != null && query.trim().length() > 120)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid transaction page, search or date range.");
        }
        if (from != null && (from.isAfter(to) || to.isAfter(LocalDate.now(ZoneId.of("Africa/Lagos")))
                || from.plusDays(366).isBefore(to))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid date range of no more than 366 days.");
        }
        UUID userId = requireUser(email).getId();
        var pageable = PageRequest.of(page, size);
        java.time.Instant fromInstant = from == null ? null : from.atStartOfDay(ZoneId.of("Africa/Lagos")).toInstant();
        java.time.Instant toInstant = to == null ? null : to.plusDays(1).atStartOfDay(ZoneId.of("Africa/Lagos")).toInstant();
        Page<DepositEntity> result = deposits.searchUserDeposits(userId,
                status == null ? "" : status.trim(), query == null ? "" : query.trim(),
                fromInstant, toInstant, pageable);
        return new PageResponse<>(toResponses(result.getContent()), result.getNumber(),
                result.getSize(), result.getTotalElements(), result.getTotalPages(), result.isLast());
    }

    @Transactional(readOnly = true)
    public List<DepositResponse> list(String email) {
        UUID userId = requireUser(email).getId();
        return toResponses(deposits.findAllByUserIdOrderByReceivedAtDesc(userId));
    }

    @Transactional(readOnly = true)
    public List<DepositResponse> recent(String email, int size) {
        if (size < 1 || size > 20) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Recent deposit size must be between 1 and 20.");
        }
        UUID userId = requireUser(email).getId();
        return toResponses(deposits.findAllByUserIdOrderByReceivedAtDesc(userId,
                PageRequest.of(0, size)).getContent());
    }


    /**
     * Records a real collection only after the Flutterwave transaction has been
     * verified server-to-server. Allocation entries are PLANNED, not transfers.
     */
    @Transactional
    public DepositResponse recordFlutterwaveDeposit(String email, String txRef, long amountMinor) {
        return recordVerifiedProviderDeposit(email, txRef, amountMinor, "FLUTTERWAVE", false);
    }

    @Transactional
    public DepositResponse recordAdminTestSalaryPayIn(String email, String txRef, long amountMinor) {
        return recordVerifiedProviderDeposit(email, txRef, amountMinor, "FLUTTERWAVE_ADMIN_TEST", true);
    }

    private DepositResponse recordVerifiedProviderDeposit(String email, String txRef, long amountMinor,
            String source, boolean adminTest) {
        AppUser user = requireUser(email);
        if (txRef == null || txRef.isBlank() || amountMinor <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Verified payment details are invalid.");
        }
        String key = "flutterwave:" + txRef.trim();
        String fingerprint = fingerprint(user.getId(), amountMinor, "NGN");
        var existing = deposits.findByUserIdAndIdempotencyKey(user.getId(), key);
        if (existing.isPresent()) {
            DepositEntity prior = existing.get();
            if (!prior.getPayloadFingerprint().equals(fingerprint) || !prior.getSource().equals(source)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This Flutterwave reference was already recorded with different payment details.");
            }
            return toResponse(prior);
        }

        String kycStatus = kycSessions == null ? "UNKNOWN" : kycSessions
                .findFirstByUserIdOrderByCreatedAtDesc(user.getId())
                .map(session -> session.getStatus()).orElse("NOT_STARTED");
        boolean kycApproved = "APPROVED".equalsIgnoreCase(kycStatus);
        List<AllocationRuleInput> inputs = kycApproved
                ? rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(user.getId()).stream()
                    .map(rule -> new AllocationRuleInput(rule.getId().toString(), rule.getName(),
                            rule.getType(), rule.getValue(), rule.getPriority(), rule.isEnabled(),
                            rule.getDestinationType(), rule.getDestinationReference()))
                    .toList()
                : List.of();
        AllocationPreview preview;
        try {
            preview = calculator.preview(amountMinor, inputs);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    exception.getMessage(), exception);
        }

        DepositEntity deposit = deposits.save(new DepositEntity(
                user.getId(), amountMinor, "NGN", source, txRef.trim(),
                key, fingerprint, "SUCCESSFUL"));
        AllocationRunEntity run = runs.save(new AllocationRunEntity(
                deposit.getId(), user.getId(), preview.totalAllocatedMinor(),
                preview.remainingMinor(), "PLANNED"));
        List<AllocationEntryEntity> plannedEntries = preview.allocations().stream()
                .map(line -> new AllocationEntryEntity(run.getId(), UUID.fromString(line.ruleId()),
                        line.name(), line.amountMinor(), "NGN", line.destinationType(), line.destinationReference(), "PLANNED"))
                .toList();
        entries.saveAll(plannedEntries);
        walletService.postVerifiedDeposit(user.getId(), deposit, run, plannedEntries);
        if (!adminTest && kycApproved) salaryCycles.recordVerifiedDeposit(user, deposit, run);
        notifications.create(user.getId(), "DEPOSIT",
                adminTest ? "Test salary pay-in received" : "Deposit received",
                adminTest
                        ? "A verified administrator-initiated test salary payment was processed through your split rules."
                        : kycApproved
                            ? "A verified Flutterwave deposit was added to your PaySplit wallets."
                            : "Your verified deposit is available, but split execution is paused until identity verification is approved.");
        auditEvents.record(user.getId(), "DEPOSIT", deposit.getId(),
                adminTest ? "ADMIN_TEST_SALARY_PAYIN_VERIFIED" : "FLUTTERWAVE_DEPOSIT_VERIFIED",
                Map.of("txRef", txRef, "amountMinor", amountMinor, "currency", "NGN", "source", source,
                        "totalAllocatedMinor", run.getTotalAllocatedMinor(),
                        "remainingMinor", run.getRemainingMinor(),
                        "skippedRuleCount", preview.skippedRules().size(),
                        "kycStatus", kycStatus,
                        "splitDeferredDueToKyc", !kycApproved,
                        "skippedRules", preview.skippedRules().stream().map(skipped -> Map.of(
                                "ruleId", skipped.ruleId(), "name", skipped.name(),
                                "requestedAmountMinor", skipped.requestedAmountMinor(),
                                "reason", skipped.reason())).toList()));
        return toResponse(deposit, run, plannedEntries);
    }

    private DepositResponse toResponse(DepositEntity deposit) {
        AllocationRunEntity run = runs.findByDepositId(deposit.getId())
                .orElseThrow(() -> new IllegalStateException("Deposit allocation record is missing."));
        List<AllocationEntryEntity> allocationEntries =
                entries.findAllByAllocationRunIdOrderByCreatedAtAsc(run.getId());
        return toResponse(deposit, run, allocationEntries);
    }

    private List<DepositResponse> toResponses(List<DepositEntity> depositsToMap) {
        if (depositsToMap.isEmpty()) return List.of();
        List<UUID> depositIds = depositsToMap.stream().map(DepositEntity::getId).toList();
        Map<UUID, AllocationRunEntity> runsByDeposit = runs.findAllByDepositIdIn(depositIds).stream()
                .collect(java.util.stream.Collectors.toMap(AllocationRunEntity::getDepositId, run -> run));
        List<UUID> runIds = runsByDeposit.values().stream().map(AllocationRunEntity::getId).toList();
        if (runIds.size() != depositIds.size()) {
            throw new IllegalStateException("A deposit allocation record is missing.");
        }
        Map<UUID, List<AllocationEntryEntity>> entriesByRun = entries
                .findAllByAllocationRunIdInOrderByCreatedAtAsc(runIds).stream()
                .collect(java.util.stream.Collectors.groupingBy(AllocationEntryEntity::getAllocationRunId));
        return depositsToMap.stream().map(deposit -> {
            AllocationRunEntity run = runsByDeposit.get(deposit.getId());
            if (run == null) throw new IllegalStateException("Deposit allocation record is missing.");
            return toResponse(deposit, run, entriesByRun.getOrDefault(run.getId(), List.of()));
        }).toList();
    }

    private DepositResponse toResponse(
            DepositEntity deposit,
            AllocationRunEntity run,
            List<AllocationEntryEntity> allocationEntries) {
        return new DepositResponse(
                deposit.getId(),
                deposit.getAmountMinor(),
                deposit.getCurrency(),
                deposit.getSource(),
                deposit.getStatus(),
                deposit.getReceivedAt(),
                run.getTotalAllocatedMinor(),
                run.getRemainingMinor(),
                allocationEntries.stream().map(DepositAllocationResponse::from).toList()
        );
    }

    private AppUser requireUser(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private String validateIdempotencyKey(String key) {
        if (key == null || key.isBlank() || key.length() > 160) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A non-empty Idempotency-Key header of at most 160 characters is required.");
        }
        return key.trim();
    }

    private String fingerprint(UUID userId, long amountMinor, String currency) {
        String payload = userId + ":" + amountMinor + ":" + currency;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }
}
