package com.paysplit.api.transfers;

import java.util.List;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransferRepository extends JpaRepository<TransferEntity, UUID> {
    Optional<TransferEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
    Optional<TransferEntity> findByReference(String reference);
    List<TransferEntity> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
    long countByStatus(String status);
import java.util.List;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
}
