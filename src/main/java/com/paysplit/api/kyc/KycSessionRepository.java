package com.paysplit.api.kyc;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KycSessionRepository extends JpaRepository<KycSessionEntity, UUID> {
    Optional<KycSessionEntity> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);
    Optional<KycSessionEntity> findFirstByUserIdAndStatusInOrderByCreatedAtDesc(UUID userId, Collection<String> statuses);
    Optional<KycSessionEntity> findByReferenceId(String referenceId);
    long countByStatus(String status);
}
