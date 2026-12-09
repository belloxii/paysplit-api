package com.paysplit.api.rules;

import com.paysplit.api.allocation.AllocationRuleType;
import java.time.Instant;
import java.util.UUID;

public record AllocationRuleResponse(
        UUID id,
        String name,
        AllocationRuleType type,
        long value,
        String currency,
        int priority,
        boolean enabled,
        String destinationType,
        String destinationReference,
        Instant createdAt
) {
    static AllocationRuleResponse from(AllocationRuleEntity rule) {
        return new AllocationRuleResponse(
                rule.getId(),
                rule.getName(),
                rule.getType(),
                rule.getValue(),
                rule.getCurrency(),
                rule.getPriority(),
                rule.isEnabled(),
                rule.getDestinationType(),
                rule.getDestinationReference(),
                rule.getCreatedAt()
        );
    }
}
