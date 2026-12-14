package com.paysplit.api.ledger;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JournalEntryRepository extends JpaRepository<JournalEntryEntity, UUID> {
    List<JournalEntryEntity> findAllByJournalTransactionIdOrderByCreatedAtAsc(UUID journalTransactionId);

    @Query("""
            select coalesce(sum(case when entry.entrySide = 'CREDIT' then entry.amountMinor else -entry.amountMinor end), 0)
            from JournalEntryEntity entry
            join LedgerAccountEntity account on account.id = entry.ledgerAccountId
            where account.walletAccountId = :walletAccountId
              and entry.currency = :currency
              and exists (select journal.id from JournalTransactionEntity journal
                          where journal.id = entry.journalTransactionId and journal.status = 'POSTED')
            """)
    long calculateWalletLiabilityBalance(@Param("walletAccountId") UUID walletAccountId,
            @Param("currency") String currency);
}
