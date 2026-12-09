package com.paysplit.api.audit;

import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AuditEventService {

    private final AuditEventRepository events;

    public AuditEventService(AuditEventRepository events) {
        this.events = events;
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
