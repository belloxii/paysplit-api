package com.paysplit.api.kyc;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface KycSessionRepository extends JpaRepository<KycSessionEntity, UUID> {
    Optional<KycSessionEntity> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);
    Optional<KycSessionEntity> findFirstByUserIdAndStatusInOrderByCreatedAtDesc(UUID userId, Collection<String> statuses);
    Optional<KycSessionEntity> findByReferenceId(String referenceId);

    @Query("select count(distinct k.userId) from KycSessionEntity k where k.status = :status")
    long countDistinctUsersByStatus(@Param("status") String status);
}
