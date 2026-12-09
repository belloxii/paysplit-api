package com.paysplit.api.beneficiaries;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ResolveBeneficiaryRequest(
        @NotBlank String bankCode,
        @NotBlank @Pattern(regexp = "^[0-9]{10}$") String accountNumber) {}
