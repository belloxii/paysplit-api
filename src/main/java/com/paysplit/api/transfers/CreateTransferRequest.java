package com.paysplit.api.transfers;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.UUID;

public record CreateTransferRequest(
        @NotNull UUID beneficiaryId,
        @NotNull UUID walletAccountId,
        @Positive long amountMinor,
        @NotBlank String narration) {}
