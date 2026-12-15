package com.paysplit.api.transfers;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransferRepository extends JpaRepository<TransferEntity, UUID> {
    Optional<TransferEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    // A webhook and a scheduled/manual reconciliation may verify the same transfer
    // concurrently. Serialize status transitions and their corresponding ledger refunds.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TransferEntity t where t.reference = :reference")
    Optional<TransferEntity> findByReference(@Param("reference") String reference);

    List<TransferEntity> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
    org.springframework.data.domain.Page<TransferEntity> findAllByUserIdAndBeneficiaryIdOrderByCreatedAtDesc(
            UUID userId, UUID beneficiaryId, Pageable pageable);
    boolean existsByUserIdAndBeneficiaryIdAndStatusIn(UUID userId, UUID beneficiaryId, List<String> statuses);
    Page<TransferEntity> findAllByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    @Query("""
            select t from TransferEntity t
            where t.userId = :userId
              and (:status is null or :status = '' or lower(t.status) = lower(:status))
              and (:query is null or :query = ''
                   or lower(t.reference) like lower(concat('%', :query, '%'))
                   or lower(coalesce(t.narration, '')) like lower(concat('%', :query, '%'))
                   or lower(coalesce(t.providerTransferId, '')) like lower(concat('%', :query, '%'))
                   or exists (select b.id from BeneficiaryEntity b where b.id = t.beneficiaryId
                              and b.userId = t.userId
                              and (lower(b.accountName) like lower(concat('%', :query, '%'))
                                   or lower(b.bankName) like lower(concat('%', :query, '%')))))
              and (cast(:from as java.time.Instant) is null or t.createdAt >= :from)
              and (cast(:to as java.time.Instant) is null or t.createdAt < :to)
            order by t.createdAt desc
            """)
    Page<TransferEntity> searchUserTransfers(@Param("userId") UUID userId,
            @Param("status") String status, @Param("query") String query,
            @Param("from") Instant from, @Param("to") Instant to, Pageable pageable);

    Page<TransferEntity> findAllByUserIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(
            UUID userId, Instant from, Instant to, Pageable pageable);
    long countByStatus(String status);

    @Query(value = """
            select to_char(date_trunc('month', created_at), 'YYYY-MM') as month,
                   coalesce(sum(amount_minor), 0) as "amountMinor"
            from payout_transfer
            where user_id = :userId and status = 'SUCCESSFUL' and created_at >= :from
            group by date_trunc('month', created_at)
            order by date_trunc('month', created_at)
            """, nativeQuery = true)
    List<com.paysplit.api.dashboard.DashboardMonthlyAmount> monthlySuccessfulTransfers(
            @Param("userId") UUID userId, @Param("from") Instant from);
}
