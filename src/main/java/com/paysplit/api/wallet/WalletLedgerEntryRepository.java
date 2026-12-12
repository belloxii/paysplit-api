package com.paysplit.api.wallet;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WalletLedgerEntryRepository extends JpaRepository<WalletLedgerEntryEntity, UUID> {
    List<WalletLedgerEntryEntity> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
    List<WalletLedgerEntryEntity> findTop100ByUserIdOrderByCreatedAtDesc(UUID userId);
    List<WalletLedgerEntryEntity> findTop100ByUserIdAndWalletAccountIdOrderByCreatedAtDesc(UUID userId, UUID walletAccountId);
    List<WalletLedgerEntryEntity> findAllByUserIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(UUID userId, Instant from, Instant to);
}