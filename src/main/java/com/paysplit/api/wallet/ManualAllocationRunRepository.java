package com.paysplit.api.wallet;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ManualAllocationRunRepository extends JpaRepository<ManualAllocationRunEntity, UUID> {
    Optional<ManualAllocationRunEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
}
