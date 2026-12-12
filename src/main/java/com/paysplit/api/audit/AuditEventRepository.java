package com.paysplit.api.audit;

import java.util.UUID;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditEventRepository extends JpaRepository<AuditEventEntity, UUID> {
    Optional<AuditEventEntity> findFirstByAggregateTypeAndAggregateIdOrderByOccurredAtDesc(String aggregateType, UUID aggregateId);
}
