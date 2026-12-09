package com.paysplit.api.salary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record SalaryScheduleRequest(
        @NotBlank @Pattern(regexp = "MONTHLY|BIWEEKLY|WEEKLY") String frequency,
        @NotNull LocalDate nextPayDate,
        @Positive Long expectedAmountMinor,
        boolean active,
        @Size(max = 240) String notes
) {}