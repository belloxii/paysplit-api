package com.paysplit.api.wallet;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WalletLedgerEntryRepository extends JpaRepository<WalletLedgerEntryEntity, UUID> {\n    boolean existsByIdempotencyKey(String idempotencyKey);
    List<WalletLedgerEntryEntity> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
    List<WalletLedgerEntryEntity> findTop100ByUserIdOrderByCreatedAtDesc(UUID userId);
    List<WalletLedgerEntryEntity> findTop100ByUserIdAndWalletAccountIdOrderByCreatedAtDesc(UUID userId, UUID walletAccountId);

    @Query("""
            select entry from WalletLedgerEntryEntity entry
            where entry.userId = :userId
              and (:entryType is null or :entryType = '' or lower(entry.entryType) = lower(:entryType))
              and (:query is null or :query = ''
                   or lower(entry.description) like lower(concat('%', :query, '%'))
                   or lower(entry.referenceType) like lower(concat('%', :query, '%')))
            order by entry.createdAt desc
            """)
    Page<WalletLedgerEntryEntity> searchAdminUserActivity(@Param("userId") UUID userId,
            @Param("entryType") String entryType, @Param("query") String query, Pageable pageable);


    List<WalletLedgerEntryEntity> findAllByUserIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(UUID userId, Instant from, Instant to);
}