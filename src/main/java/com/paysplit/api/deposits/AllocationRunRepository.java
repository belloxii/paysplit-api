package com.paysplit.api.deposits;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AllocationRunRepository extends JpaRepository<AllocationRunEntity, UUID> {

    Optional<AllocationRunEntity> findByDepositId(UUID depositId);
}
