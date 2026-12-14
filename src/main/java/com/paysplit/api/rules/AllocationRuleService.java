package com.paysplit.api.rules;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.deposits.AllocationEntryRepository;
import com.paysplit.api.beneficiaries.BeneficiaryRepository;
import com.paysplit.api.allocation.AllocationCalculator;
import com.paysplit.api.allocation.AllocationPreview;
import com.paysplit.api.allocation.AllocationRuleInput;
import com.paysplit.api.allocation.AllocationRuleType;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.kyc.KycSessionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import com.paysplit.api.wallet.SavingsWalletMetadataRepository;
import com.paysplit.api.wallet.ManualAllocationEntryRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AllocationRuleService {
    private static final long MAX_BASIS_POINTS = 10_000L;
    private final AllocationRuleRepository rules;
    private final BeneficiaryRepository beneficiaries;
    private final SavingsWalletMetadataRepository savingsWallets;
    private final AppUserRepository users;
    private final AllocationCalculator calculator;
    private final AuditEventService auditEvents;
    private final KycSessionRepository kycSessions;
    private final AllocationEntryRepository allocationEntries;
    private final ManualAllocationEntryRepository manualAllocationEntries;

    public AllocationRuleService(AllocationRuleRepository rules, BeneficiaryRepository beneficiaries,
            SavingsWalletMetadataRepository savingsWallets, AppUserRepository users,
            AllocationCalculator calculator, AuditEventService auditEvents) {
        this(rules, beneficiaries, savingsWallets, users, calculator, auditEvents, null);
    }

    public AllocationRuleService(AllocationRuleRepository rules, BeneficiaryRepository beneficiaries,
            SavingsWalletMetadataRepository savingsWallets, AppUserRepository users,
            AllocationCalculator calculator, AuditEventService auditEvents, KycSessionRepository kycSessions) {
        this(rules, beneficiaries, savingsWallets, users, calculator, auditEvents, kycSessions, null, null);
    }

    @Autowired
    public AllocationRuleService(AllocationRuleRepository rules, BeneficiaryRepository beneficiaries,
            SavingsWalletMetadataRepository savingsWallets, AppUserRepository users,
            AllocationCalculator calculator, AuditEventService auditEvents, KycSessionRepository kycSessions,
            AllocationEntryRepository allocationEntries, ManualAllocationEntryRepository manualAllocationEntries) {
        this.rules = rules; this.beneficiaries = beneficiaries; this.savingsWallets = savingsWallets;
        this.users = users; this.calculator = calculator; this.auditEvents = auditEvents;
        this.kycSessions = kycSessions; this.allocationEntries = allocationEntries;
        this.manualAllocationEntries = manualAllocationEntries;
    }

    @Transactional(readOnly = true)
    public List<AllocationRuleResponse> list(String email) {
        UUID userId = requireUser(email).getId();
        LocalDate firstOfMonth = LocalDate.now(ZoneId.of("Africa/Lagos")).withDayOfMonth(1);
        Instant from = firstOfMonth.atStartOfDay(ZoneId.of("Africa/Lagos")).toInstant();
        Instant to = firstOfMonth.plusMonths(1).atStartOfDay(ZoneId.of("Africa/Lagos")).toInstant();
        List<String> countedStatuses = List.of("POSTED", "PENDING_TRANSFER", "PROCESSING",
                "TRANSFER_SUCCESSFUL", "TRANSFER_FAILED", "SUCCESSFUL", "FAILED");
        return rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(userId).stream()
                .map(rule -> {
                    long automatic = allocationEntries == null ? 0
                            : allocationEntries.sumAutomaticAllocatedForRule(rule.getId(), from, to, countedStatuses);
                    long manual = manualAllocationEntries == null ? 0
                            : manualAllocationEntries.sumManualAllocatedForRule(rule.getId(), from, to);
                    return AllocationRuleResponse.from(rule, automatic + manual);
                }).toList();
    }

    @Transactional
    public AllocationRuleResponse create(String email, AllocationRuleRequest request) {
        AppUser user = requireUserForUpdate(email);
        validateValue(request.type(), request.value());
        validatePriority(request.priority());
        String destinationType = normaliseType(request.destinationType());
        String destinationReference = cleanReference(request.destinationReference());
        validateDestination(user.getId(), destinationType, destinationReference);
        ensureUniqueDestination(user.getId(), destinationType, destinationReference, null);
        boolean enabled = request.enabled() && isKycApproved(user.getId());
        AllocationRuleEntity saved = rules.save(new AllocationRuleEntity(user.getId(), request.name().trim(),
                request.type(), request.value(), request.priority(), enabled,
                destinationType, destinationReference));
        auditEvents.record(user.getId(), "ALLOCATION_RULE", saved.getId(), "RULE_CREATED",
                Map.of("name", saved.getName(), "type", saved.getType().name(), "value", saved.getValue(),
                        "destinationType", destinationType, "enabled", enabled));
        return AllocationRuleResponse.from(saved);
    }

    @Transactional
    public AllocationRuleResponse update(String email, UUID ruleId, AllocationRuleRequest request) {
        UUID userId = requireUserForUpdate(email).getId();
        AllocationRuleEntity rule = findOwnedRule(ruleId, userId);
        validateValue(request.type(), request.value());
        validatePriority(request.priority());
        String destinationType = normaliseType(request.destinationType());
        String destinationReference = cleanReference(request.destinationReference());
        validateDestination(userId, destinationType, destinationReference);
        ensureUniqueDestination(userId, destinationType, destinationReference, ruleId);
        if (request.enabled() && !isKycApproved(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Complete identity verification before activating split rules.");
        }
        rule.update(request.name().trim(), request.type(), request.value(), request.priority(),
                request.enabled(), destinationType, destinationReference);
        auditEvents.record(userId, "ALLOCATION_RULE", rule.getId(), "RULE_UPDATED",
                Map.of("name", rule.getName(), "type", rule.getType().name(), "value", rule.getValue(),
                        "destinationType", destinationType));
        return AllocationRuleResponse.from(rule);
    }

    @Transactional
    public void delete(String email, UUID ruleId) {
        UUID userId = requireUser(email).getId();
        AllocationRuleEntity rule = findOwnedRule(ruleId, userId);
        auditEvents.record(userId, "ALLOCATION_RULE", rule.getId(), "RULE_DELETED",
                Map.of("name", rule.getName(), "type", rule.getType().name(), "value", rule.getValue()));
        rules.delete(rule);
    }

    @Transactional(readOnly = true)
    public AllocationPreview preview(String email, long depositAmountMinor) {
        UUID userId = requireUser(email).getId();
        List<AllocationRuleInput> inputs = rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(userId)
                .stream().map(rule -> new AllocationRuleInput(rule.getId().toString(), rule.getName(),
                        rule.getType(), rule.getValue(), rule.getPriority(), rule.isEnabled(),
                        rule.getDestinationType(), rule.getDestinationReference())).toList();
        try { return calculator.preview(depositAmountMinor, inputs); }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, exception.getMessage(), exception);
        }
    }

    private void validateDestination(UUID userId, String type, String reference) {
        if ("BENEFICIARY".equals(type)) {
            UUID id = parseReference(reference, "A beneficiary must be selected for beneficiary payout rules.");
            if (beneficiaries.findByIdAndUserIdAndArchivedFalse(id, userId).isEmpty())
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "The selected beneficiary does not belong to this account.");
            return;
        }
        if ("WALLET".equals(type)) {
            UUID id = parseReference(reference, "Select a savings wallet for this allocation rule.");
            if (!savingsWallets.existsByWalletAccountIdAndUserIdAndArchivedFalse(id, userId))
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "The selected savings wallet does not belong to this account or is archived.");
            return;
        }
        if ("LABEL".equals(type)) {
            if (reference != null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Label destinations cannot contain a destination reference.");
            return;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported allocation destination type.");
    }

    private void ensureUniqueDestination(UUID userId, String type, String reference, UUID excludedRuleId) {
        if (!"WALLET".equals(type) && !"BENEFICIARY".equals(type)) return;
        boolean duplicate = rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(userId).stream()
                .anyMatch(existing -> type.equalsIgnoreCase(existing.getDestinationType())
                        && reference.equals(existing.getDestinationReference())
                        && !existing.getId().equals(excludedRuleId));
        if (duplicate) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "This destination already has an allocation rule. Edit the existing rule instead.");
    }

    private UUID parseReference(String reference, String message) {
        if (reference == null || reference.isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        try { return UUID.fromString(reference.trim()); }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The destination reference is invalid.", exception);
        }
    }

    private String normaliseType(String value) {
        return value == null ? "" : value.trim().toUpperCase(java.util.Locale.ROOT);
    }
    private AppUser requireUser(String email) {
        return users.findByEmailIgnoreCase(email).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private AppUser requireUserForUpdate(String email) {
        return users.findByEmailIgnoreCaseForUpdate(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private void validatePriority(int priority) {
        if (priority < 1 || priority > 10) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Rule priority must be between 1 and 10, with 1 being highest.");
        }
    }
    private AllocationRuleEntity findOwnedRule(UUID id, UUID userId) {
        return rules.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Allocation rule was not found."));
    }
    private void validateValue(AllocationRuleType type, long value) {
        if (type == AllocationRuleType.PERCENTAGE && value > MAX_BASIS_POINTS)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Percentage value must be between 1 and 10000 basis points.");
    }
    private String cleanReference(String reference) {
        return reference == null || reference.isBlank() ? null : reference.trim();
    }
    private boolean isKycApproved(UUID userId) {
        return kycSessions != null && kycSessions.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .map(session -> "APPROVED".equalsIgnoreCase(session.getStatus())).orElse(false);
    }

}
