package com.paysplit.api.transfers;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransferRepository extends JpaRepository<TransferEntity, UUID> {
    Optional<TransferEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
    Optional<TransferEntity> findByReference(String reference);
    List<TransferEntity> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
    Page<TransferEntity> findAllByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);
    Page<TransferEntity> findAllByUserIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(
            UUID userId, Instant from, Instant to, Pageable pageable);
    long countByStatus(String status);
}
