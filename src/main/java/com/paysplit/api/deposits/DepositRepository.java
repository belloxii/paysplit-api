package com.paysplit.api.deposits;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepositRepository extends JpaRepository<DepositEntity, UUID> {

    Optional<DepositEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    Optional<DepositEntity> findByIdAndUserId(UUID id, UUID userId);

    List<DepositEntity> findAllByUserIdOrderByReceivedAtDesc(UUID userId);
}
