package com.paysplit.api.allocation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class AllocationCalculatorTest {

    private final AllocationCalculator calculator = new AllocationCalculator();

    @Test
    void calculatesFixedAndPercentageRulesAgainstGrossDeposit() {
        AllocationPreview result = calculator.preview(60_000_000L, List.of(
                new AllocationRuleInput("savings", "Savings", AllocationRuleType.FIXED,
                        20_000_000L, 1, true),
                new AllocationRuleInput("family", "Family", AllocationRuleType.FIXED,
                        10_000_000L, 2, true),
                new AllocationRuleInput("giving", "Giving", AllocationRuleType.PERCENTAGE,
                        1_000L, 3, true)
        ));

        assertEquals(6_000_000L, result.allocations().get(2).amountMinor());
        assertEquals(36_000_000L, result.totalAllocatedMinor());
        assertEquals(24_000_000L, result.remainingMinor());
    }

    @Test
    void ignoresDisabledRules() {
        AllocationPreview result = calculator.preview(10_000L, List.of(
                new AllocationRuleInput("rent", "Rent", AllocationRuleType.FIXED,
                        3_000L, 1, true),
                new AllocationRuleInput("old", "Old rule", AllocationRuleType.FIXED,
                        9_000L, 2, false)
        ));

        assertEquals(3_000L, result.totalAllocatedMinor());
        assertEquals(7_000L, result.remainingMinor());
        assertEquals(1, result.allocations().size());
    }

    @Test
    void roundsPercentageDownToMinorUnit() {
        AllocationPreview result = calculator.preview(101L, List.of(
                new AllocationRuleInput("one-percent", "One percent",
                        AllocationRuleType.PERCENTAGE, 100L, 1, true)
        ));

        assertEquals(1L, result.totalAllocatedMinor());
        assertEquals(100L, result.remainingMinor());
    }

    @Test
    void rejectsRulesThatExceedDeposit() {
        assertThrows(IllegalArgumentException.class, () -> calculator.preview(10_000L, List.of(
                new AllocationRuleInput("rent", "Rent", AllocationRuleType.FIXED,
                        8_000L, 1, true),
                new AllocationRuleInput("family", "Family", AllocationRuleType.FIXED,
                        3_000L, 2, true)
        )));
    }

    @Test
    void rejectsPercentageAboveOneHundredPercent() {
        assertThrows(IllegalArgumentException.class, () -> calculator.preview(10_000L, List.of(
                new AllocationRuleInput("bad", "Invalid", AllocationRuleType.PERCENTAGE,
                        10_001L, 1, true)
        )));
    }

    @Test
    void rejectsNullRulesWithAValidationError() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.preview(10_000L, java.util.Arrays.asList((AllocationRuleInput) null)));
    }

    @Test
    void rejectsDuplicateRuleIds() {
        assertThrows(IllegalArgumentException.class, () -> calculator.preview(10_000L, List.of(
                new AllocationRuleInput("same", "One", AllocationRuleType.FIXED,
                        1_000L, 1, true),
                new AllocationRuleInput("same", "Two", AllocationRuleType.FIXED,
                        1_000L, 2, true)
        )));
    }
}
