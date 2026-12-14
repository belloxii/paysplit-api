package com.paysplit.api.ledger;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JournalTransactionRepository extends JpaRepository<JournalTransactionEntity, UUID> {
    Optional<JournalTransactionEntity> findByIdempotencyKey(String idempotencyKey);
}
