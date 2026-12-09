package com.paysplit.api.rules;

import com.paysplit.api.allocation.AllocationRuleType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "allocation_rule")
public class AllocationRuleEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "rule_type", nullable = false, length = 20)
    private AllocationRuleType type;

    // FIXED values are minor currency units; PERCENTAGE values are basis points.
    @Column(name = "value", nullable = false)
    private long value;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private int priority;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "destination_type", nullable = false, length = 30)
    private String destinationType;

    @Column(name = "destination_reference", length = 160)
    private String destinationReference;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AllocationRuleEntity() {
    }

    public AllocationRuleEntity(
            UUID userId,
            String name,
            AllocationRuleType type,
            long value,
            int priority,
            boolean enabled,
            String destinationType,
            String destinationReference) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.name = name;
        this.type = type;
        this.value = value;
        this.currency = "NGN";
        this.priority = priority;
        this.enabled = enabled;
        this.destinationType = destinationType;
        this.destinationReference = destinationReference;
    }

    public void update(
            String name,
            AllocationRuleType type,
            long value,
            int priority,
            boolean enabled,
            String destinationType,
            String destinationReference) {
        this.name = name;
        this.type = type;
        this.value = value;
        this.priority = priority;
        this.enabled = enabled;
        this.destinationType = destinationType;
        this.destinationReference = destinationReference;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getName() { return name; }
    public AllocationRuleType getType() { return type; }
    public long getValue() { return value; }
    public String getCurrency() { return currency; }
    public int getPriority() { return priority; }
    public boolean isEnabled() { return enabled; }
    public String getDestinationType() { return destinationType; }
    public String getDestinationReference() { return destinationReference; }
    public Instant getCreatedAt() { return createdAt; }
}
