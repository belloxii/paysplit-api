package com.paysplit.api.payments;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;

public interface PaymentIntentRepository extends JpaRepository<PaymentIntentEntity, UUID> {
    Optional<PaymentIntentEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
    Optional<PaymentIntentEntity> findByTxRefAndUserId(String txRef, UUID userId);
    Optional<PaymentIntentEntity> findByTxRef(String txRef);

    /** Serializes webhook and browser-return verification for the same payment intent. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentIntentEntity p where p.id = :id")
    Optional<PaymentIntentEntity> findByIdForUpdate(@Param("id") UUID id);
    long countByStatus(String status);
    Page<PaymentIntentEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);
    Page<PaymentIntentEntity> findAllByStatusIgnoreCaseOrderByCreatedAtDesc(String status, Pageable pageable);
    Page<PaymentIntentEntity> findAllByAdminInitiatedByIsNotNullOrderByCreatedAtDesc(Pageable pageable);

    @Query("""
            select p from PaymentIntentEntity p
            where (:status is null or :status = '' or lower(p.status) = lower(:status))
              and (:query is null or :query = ''
                   or lower(p.txRef) like lower(concat('%', :query, '%'))
                   or exists (select u.id from AppUser u where u.id = p.userId
                              and (lower(u.email) like lower(concat('%', :query, '%'))
                                   or lower(u.fullName) like lower(concat('%', :query, '%')))))
              and (cast(:from as java.time.Instant) is null or p.createdAt >= :from)
              and (cast(:to as java.time.Instant) is null or p.createdAt < :to)
            """)
    Page<PaymentIntentEntity> searchAdmin(@Param("status") String status,
            @Param("query") String query, @Param("from") Instant from,
            @Param("to") Instant to, Pageable pageable);

}
