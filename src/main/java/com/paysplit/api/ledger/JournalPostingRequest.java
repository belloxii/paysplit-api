package com.paysplit.api.ledger;

import java.util.List;
import java.util.UUID;

public record JournalPostingRequest(
        String idempotencyKey,
        String referenceType,
        UUID referenceId,
        String currency,
        String description,
        List<JournalLine> lines) {}
