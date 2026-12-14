package com.paysplit.api.rules;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AllocationRuleRepository extends JpaRepository<AllocationRuleEntity, UUID> {

    List<AllocationRuleEntity> findAllByUserIdOrderByPriorityAscCreatedAtAsc(UUID userId);

    Optional<AllocationRuleEntity> findByIdAndUserId(UUID id, UUID userId);
}
