package com.paysplit.api.kyc;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface KycSessionRepository extends JpaRepository<KycSessionEntity, UUID> {
    Optional<KycSessionEntity> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);
    Optional<KycSessionEntity> findFirstByUserIdAndStatusInOrderByCreatedAtDesc(UUID userId, Collection<String> statuses);
    Optional<KycSessionEntity> findByReferenceId(String referenceId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select session from KycSessionEntity session where session.referenceId = :referenceId")
    Optional<KycSessionEntity> findByReferenceIdForUpdate(@Param("referenceId") String referenceId);
    Page<KycSessionEntity> findAllByStatusOrderByCreatedAtAsc(String status, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select session from KycSessionEntity session where session.id = :id")
    Optional<KycSessionEntity> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
            select count(distinct k.userId) from KycSessionEntity k
            where k.status = :status
              and k.createdAt = (
                  select max(latest.createdAt) from KycSessionEntity latest
                  where latest.userId = k.userId
              )
            """)
    long countUsersByLatestStatus(@Param("status") String status);
}
