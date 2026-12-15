package com.paysplit.api.deposits;

import java.util.List;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.Optional;
import java.util.UUID;
import com.paysplit.api.user.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DepositRepository extends JpaRepository<DepositEntity, UUID> {
    Optional<DepositEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
    Optional<DepositEntity> findByIdAndUserId(UUID id, UUID userId);
    Optional<DepositEntity> findBySourceAndExternalReference(String source, String externalReference);
    Optional<DepositEntity> findByExternalReference(String externalReference);
    List<DepositEntity> findAllByUserIdOrderByReceivedAtDesc(UUID userId);
    long countBySourceAndStatus(String source, String status);

    Page<DepositEntity> findAllByUserIdOrderByReceivedAtDesc(UUID userId, Pageable pageable);

    Page<DepositEntity> findAllBySourceAndStatusOrderByReceivedAtDesc(
            String source, String status, Pageable pageable);

    /** Money paid in through Flutterwave, including administrator test salary pay-ins. */
    @Query("select coalesce(sum(d.amountMinor), 0) from DepositEntity d "
            + "where d.source in ('FLUTTERWAVE', 'FLUTTERWAVE_ADMIN_TEST') and d.status = 'SUCCESSFUL'")
    long sumPaidAmountMinor();

    @Query("select coalesce(sum(d.amountMinor), 0) from DepositEntity d where d.userId = :userId "
            + "and d.source in ('FLUTTERWAVE', 'FLUTTERWAVE_ADMIN_TEST') and d.status = 'SUCCESSFUL'")
    long sumPaidAmountMinorByUserId(@Param("userId") UUID userId);

    @Query("select count(distinct d.userId) from DepositEntity d "
            + "where d.source in ('FLUTTERWAVE', 'FLUTTERWAVE_ADMIN_TEST') and d.status = 'SUCCESSFUL'")
    long countPaidUsers();


    @Query("""
            select d from DepositEntity d
            where d.userId = :userId
              and (:status is null or :status = '' or lower(d.status) = lower(:status))
              and (:query is null or :query = ''
                   or lower(d.source) like lower(concat('%', :query, '%'))
                   or lower(coalesce(d.externalReference, '')) like lower(concat('%', :query, '%')))
              and (cast(:from as java.time.Instant) is null or d.receivedAt >= :from)
              and (cast(:to as java.time.Instant) is null or d.receivedAt < :to)
            order by d.receivedAt desc
            """)
    Page<DepositEntity> searchUserDeposits(@Param("userId") UUID userId,
            @Param("status") String status, @Param("query") String query,
            @Param("from") Instant from, @Param("to") Instant to, Pageable pageable);


    @Query(value = """
            select d from DepositEntity d, AppUser u
            where d.userId = u.id
              and d.source = 'FLUTTERWAVE'
              and (:status is null or :status = '' or lower(d.status) = lower(:status))
              and (:query is null or :query = ''
                   or lower(coalesce(d.externalReference, '')) like lower(concat('%', :query, '%'))
                   or lower(u.fullName) like lower(concat('%', :query, '%'))
                   or lower(u.email) like lower(concat('%', :query, '%')))
              and (cast(:from as java.time.Instant) is null or d.receivedAt >= :from)
              and (cast(:to as java.time.Instant) is null or d.receivedAt < :to)
            order by d.receivedAt desc
            """,
            countQuery = """
            select count(d) from DepositEntity d, AppUser u
            where d.userId = u.id
              and d.source = 'FLUTTERWAVE'
              and (:status is null or :status = '' or lower(d.status) = lower(:status))
              and (:query is null or :query = ''
                   or lower(coalesce(d.externalReference, '')) like lower(concat('%', :query, '%'))
                   or lower(u.fullName) like lower(concat('%', :query, '%'))
                   or lower(u.email) like lower(concat('%', :query, '%')))
              and (cast(:from as java.time.Instant) is null or d.receivedAt >= :from)
              and (cast(:to as java.time.Instant) is null or d.receivedAt < :to)
            """)
    Page<DepositEntity> searchAdminSalaryDeposits(@Param("status") String status,
            @Param("query") String query, @Param("from") Instant from,
            @Param("to") Instant to, Pageable pageable);


    Page<DepositEntity> findAllByUserIdAndReceivedAtGreaterThanEqualAndReceivedAtLessThanOrderByReceivedAtDesc(
            UUID userId, Instant from, Instant to, Pageable pageable);

    @Query(value = """
            select to_char(date_trunc('month', received_at), 'YYYY-MM') as month,
                   coalesce(sum(amount_minor), 0) as "amountMinor"
            from deposit
            where user_id = :userId
              and source in ('FLUTTERWAVE', 'FLUTTERWAVE_ADMIN_TEST')
              and status = 'SUCCESSFUL'
              and received_at >= :from
            group by date_trunc('month', received_at)
            order by date_trunc('month', received_at)
            """, nativeQuery = true)
    List<com.paysplit.api.dashboard.DashboardMonthlyAmount> monthlyVerifiedDeposits(
            @Param("userId") UUID userId, @Param("from") Instant from);

}
