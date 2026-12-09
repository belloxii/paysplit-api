package com.paysplit.api.allocation;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class AllocationCalculator {

    private static final long BASIS_POINTS_DENOMINATOR = 10_000L;

    /**
     * Calculates percentages against gross income. Rules are evaluated by
     * ascending priority; Java's stable sort preserves the caller's creation-time
     * order for rules with equal priority.
     *
     * A rule that cannot be funded is skipped rather than causing the whole
     * salary run to fail. Later rules are still evaluated against the remaining
     * balance. Percentage amounts are always calculated from gross income.
     */
    public AllocationPreview preview(long depositAmountMinor, List<AllocationRuleInput> rules) {
        if (depositAmountMinor <= 0) {
            throw new IllegalArgumentException("Deposit amount must be greater than zero.");
        }
        if (rules == null) {
            throw new IllegalArgumentException("Allocation rules are required.");
        }

        Set<String> seenIds = new HashSet<>();
        for (AllocationRuleInput rule : rules) {
            validateRule(rule, seenIds);
        }

        List<AllocationRuleInput> orderedRules = rules.stream()
                .filter(AllocationRuleInput::enabled)
                .sorted(Comparator.comparingInt(AllocationRuleInput::priority))
                .toList();

        List<AllocationLine> lines = new ArrayList<>();
        List<AllocationSkippedRule> skipped = new ArrayList<>();
        long totalAllocated = 0L;

        for (AllocationRuleInput rule : orderedRules) {
            long amount = calculateAmount(depositAmountMinor, rule);
            if ("BENEFICIARY".equalsIgnoreCase(rule.destinationType())) {
                if (amount < 100L) {
                    skipped.add(new AllocationSkippedRule(rule.id(), rule.name().trim(), amount,
                            "BELOW_MINIMUM_BANK_TRANSFER"));
                    continue;
                }
                if (rule.type() == AllocationRuleType.FIXED && amount % 100L != 0L) {
                    skipped.add(new AllocationSkippedRule(rule.id(), rule.name().trim(), amount,
                            "FIXED_BENEFICIARY_PAYOUT_MUST_BE_WHOLE_NAIRA"));
                    continue;
                }
                if (rule.type() == AllocationRuleType.PERCENTAGE) {
                    amount -= amount % 100L;
                }
            }
            if (amount == 0L) {
                skipped.add(new AllocationSkippedRule(rule.id(), rule.name().trim(), 0L,
                        "ROUNDED_TO_ZERO"));
                continue;
            }

            long remaining = depositAmountMinor - totalAllocated;
            if (amount > remaining) {
                skipped.add(new AllocationSkippedRule(rule.id(), rule.name().trim(), amount,
                        "INSUFFICIENT_REMAINING_FUNDS"));
                continue;
            }

            totalAllocated = Math.addExact(totalAllocated, amount);
            lines.add(new AllocationLine(rule.id(), rule.name().trim(), amount,
                    rule.destinationType(), rule.destinationReference()));
        }

        return new AllocationPreview(
                depositAmountMinor,
                totalAllocated,
                depositAmountMinor - totalAllocated,
                lines,
                skipped
        );
    }

    private void validateRule(AllocationRuleInput rule, Set<String> seenIds) {
        if (rule == null) {
            throw new IllegalArgumentException("Allocation rule cannot be null.");
        }
        if (rule.id() == null || rule.id().isBlank()) {
            throw new IllegalArgumentException("Every allocation rule must have an ID.");
        }
        if (!seenIds.add(rule.id())) {
            throw new IllegalArgumentException("Allocation rule IDs must be unique.");
        }
        if (rule.name() == null || rule.name().isBlank()) {
            throw new IllegalArgumentException("Allocation rule name is required.");
        }
        if (rule.type() == null) {
            throw new IllegalArgumentException("Allocation rule type is required.");
        }
        if (rule.value() <= 0) {
            throw new IllegalArgumentException("Allocation rule value must be greater than zero.");
        }
        if (rule.type() == AllocationRuleType.PERCENTAGE
                && rule.value() > BASIS_POINTS_DENOMINATOR) {
            throw new IllegalArgumentException("Percentage rules cannot exceed 100%.");
        }
    }

    private long calculateAmount(long depositAmountMinor, AllocationRuleInput rule) {
        if (rule.type() == AllocationRuleType.FIXED) {
            return rule.value();
        }
        return BigInteger.valueOf(depositAmountMinor)
                .multiply(BigInteger.valueOf(rule.value()))
                .divide(BigInteger.valueOf(BASIS_POINTS_DENOMINATOR))
                .longValueExact();
    }
}
