package com.paysplit.api.audit;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AuditEventService {

    private final AuditEventRepository events;

    public AuditEventService(AuditEventRepository events) {
        this.events = events;
    }

    public Map<String, Object> latestDetails(String aggregateType, UUID aggregateId) {
        return events.findFirstByAggregateTypeAndAggregateIdOrderByOccurredAtDesc(aggregateType, aggregateId)
                .map(AuditEventEntity::getDetails).orElse(Map.of());
    }

    public void record(
            UUID userId,
            String aggregateType,
            UUID aggregateId,
            String eventType,
            Map<String, Object> details) {
        events.save(new AuditEventEntity(
                userId, aggregateType, aggregateId, eventType, details));
    }
}
