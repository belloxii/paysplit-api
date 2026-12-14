package com.paysplit.api.salary;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalaryCycleRepository extends JpaRepository<SalaryCycleEntity, UUID> {
    List<SalaryCycleEntity> findAllByUserIdOrderByProcessedAtDesc(UUID userId);
    Optional<SalaryCycleEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
}