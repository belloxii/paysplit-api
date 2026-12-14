package com.paysplit.api.allocation;

import jakarta.validation.constraints.Positive;

public record AllocationPreviewRequest(
        @Positive long depositAmountMinor
) {
}
