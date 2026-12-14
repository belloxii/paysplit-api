package com.paysplit.api.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "journal_entry")
public class JournalEntryEntity {
    @Id private UUID id;
    @Column(name = "journal_transaction_id", nullable = false) private UUID journalTransactionId;
    @Column(name = "ledger_account_id", nullable = false) private UUID ledgerAccountId;
    @Column(name = "entry_side", nullable = false, length = 6) private String entrySide;
    @Column(name = "amount_minor", nullable = false) private long amountMinor;
    @Column(nullable = false, length = 3) private String currency;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected JournalEntryEntity() {}
    public JournalEntryEntity(UUID journalTransactionId, UUID ledgerAccountId,
            String entrySide, long amountMinor, String currency) {
        this.id = UUID.randomUUID();
        this.journalTransactionId = journalTransactionId;
        this.ledgerAccountId = ledgerAccountId;
        this.entrySide = entrySide;
        this.amountMinor = amountMinor;
        this.currency = currency;
        this.createdAt = Instant.now();
    }
    public UUID getId() { return id; }
    public UUID getJournalTransactionId() { return journalTransactionId; }
    public UUID getLedgerAccountId() { return ledgerAccountId; }
    public String getEntrySide() { return entrySide; }
    public long getAmountMinor() { return amountMinor; }
    public String getCurrency() { return currency; }
    public Instant getCreatedAt() { return createdAt; }
}
