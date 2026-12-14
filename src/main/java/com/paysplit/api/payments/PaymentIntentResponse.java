package com.paysplit.api.payments;

import java.time.Instant;
import java.util.UUID;

public record PaymentIntentResponse(
        UUID id, String txRef, long amountMinor, String currency,
        String status, String checkoutUrl, Instant createdAt) {
    public static PaymentIntentResponse from(PaymentIntentEntity intent) {
        return new PaymentIntentResponse(intent.getId(), intent.getTxRef(),
                intent.getAmountMinor(), intent.getCurrency(), intent.getStatus(),
                intent.getCheckoutUrl(), intent.getCreatedAt());
    }
}
