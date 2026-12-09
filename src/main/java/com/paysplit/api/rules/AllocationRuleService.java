package com.paysplit.api.rules;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.beneficiaries.BeneficiaryRepository;
import com.paysplit.api.allocation.AllocationCalculator;
import com.paysplit.api.allocation.AllocationPreview;
import com.paysplit.api.allocation.AllocationRuleInput;
import com.paysplit.api.allocation.AllocationRuleType;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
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
    private final AppUserRepository users;
    private final AllocationCalculator calculator;
    private final AuditEventService auditEvents;

    public AllocationRuleService(
            AllocationRuleRepository rules,
            BeneficiaryRepository beneficiaries,
            AppUserRepository users,
            AllocationCalculator calculator,
            AuditEventService auditEvents) {
        this.rules = rules;
        this.beneficiaries = beneficiaries;
        this.users = users;
        this.calculator = calculator;
        this.auditEvents = auditEvents;
    }

    @Transactional(readOnly = true)
    public List<AllocationRuleResponse> list(String email) {
        UUID userId = requireUser(email).getId();
        return rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(userId)
                .stream()
                .map(AllocationRuleResponse::from)
                .toList();
    }

    @Transactional
    public AllocationRuleResponse create(String email, AllocationRuleRequest request) {
        AppUser user = requireUser(email);
        validateValue(request.type(), request.value());
        validateDestination(user.getId(), request.destinationType(), request.destinationReference());
        AllocationRuleEntity saved = rules.save(new AllocationRuleEntity(
                user.getId(),
                request.name().trim(),
                request.type(),
                request.value(),
                request.priority(),
                request.enabled(),
                request.destinationType().trim().toUpperCase(java.util.Locale.ROOT),
                cleanReference(request.destinationReference())
        ));
        auditEvents.record(user.getId(), "ALLOCATION_RULE", saved.getId(), "RULE_CREATED",
                Map.of("name", saved.getName(), "type", saved.getType().name(), "value", saved.getValue()));
        return AllocationRuleResponse.from(saved);
    }

    @Transactional
    public AllocationRuleResponse update(
            String email, UUID ruleId, AllocationRuleRequest request) {
        UUID userId = requireUser(email).getId();
        validateValue(request.type(), request.value());
        validateDestination(userId, request.destinationType(), request.destinationReference());
        AllocationRuleEntity rule = findOwnedRule(ruleId, userId);
        rule.update(
                request.name().trim(),
                request.type(),
                request.value(),
                request.priority(),
                request.enabled(),
                request.destinationType().trim().toUpperCase(java.util.Locale.ROOT),
                cleanReference(request.destinationReference())
        );
        auditEvents.record(userId, "ALLOCATION_RULE", rule.getId(), "RULE_UPDATED",
                Map.of("name", rule.getName(), "type", rule.getType().name(), "value", rule.getValue()));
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
        List<AllocationRuleInput> inputs = rules
                .findAllByUserIdOrderByPriorityAscCreatedAtAsc(userId)
                .stream()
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
        try {
            return calculator.preview(depositAmountMinor, inputs);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    exception.getMessage(), exception);
        }
    }

    private AppUser requireUser(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private AllocationRuleEntity findOwnedRule(UUID id, UUID userId) {
        return rules.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Allocation rule was not found."));
    }

    private void validateDestination(UUID userId, String destinationType, String destinationReference) {
        String type = destinationType == null ? "" : destinationType.trim().toUpperCase(java.util.Locale.ROOT);
        if ("BENEFICIARY".equals(type)) {
            if (destinationReference == null || destinationReference.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "A beneficiary must be selected for beneficiary payout rules.");
            }
            UUID beneficiaryId;
            try {
                beneficiaryId = UUID.fromString(destinationReference.trim());
            } catch (IllegalArgumentException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "The beneficiary reference is invalid.", exception);
            }
            if (beneficiaries.findByIdAndUserId(beneficiaryId, userId).isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "The selected beneficiary does not belong to this account.");
            }
            return;
        }
        if ("LABEL".equals(type) || "WALLET".equals(type)) {
            if (destinationReference != null && !destinationReference.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Wallet destinations cannot contain a beneficiary reference.");
            }
            return;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported allocation destination type.");
    }

    private void validateValue(AllocationRuleType type, long value) {
        if (type == AllocationRuleType.PERCENTAGE && value > MAX_BASIS_POINTS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Percentage value must be between 1 and 10000 basis points.");
        }
    }

    private String cleanReference(String reference) {
        return reference == null || reference.isBlank() ? null : reference.trim();
    }
}
