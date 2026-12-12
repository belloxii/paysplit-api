package com.paysplit.api.wallet;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ManualAllocationEntryRepository extends JpaRepository<ManualAllocationEntryEntity, UUID> {
    List<ManualAllocationEntryEntity> findAllByRunIdOrderByCreatedAtAsc(UUID runId);

    @Query("""
            select coalesce(sum(e.amountMinor), 0)
            from ManualAllocationEntryEntity e
            where e.ruleId = :ruleId and e.createdAt >= :from and e.createdAt < :to
            """)
    long sumManualAllocatedForRule(@Param("ruleId") UUID ruleId,
            @Param("from") Instant from, @Param("to") Instant to);
}
