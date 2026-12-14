package com.paysplit.api.ledger;

import java.util.UUID;

public record JournalLine(UUID ledgerAccountId, String side, long amountMinor) {}
