package com.paysplit.api.deposits;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.repository.query.Param;

public interface AllocationEntryRepository extends JpaRepository<AllocationEntryEntity, UUID> {

    List<AllocationEntryEntity> findAllByAllocationRunIdOrderByCreatedAtAsc(UUID allocationRunId);

    List<AllocationEntryEntity> findAllByAllocationRunIdInOrderByCreatedAtAsc(List<UUID> allocationRunIds);

    List<AllocationEntryEntity> findTop50ByStatusAndDestinationTypeOrderByCreatedAtAsc(
            String status, String destinationType);

    Optional<AllocationEntryEntity> findByTransferId(UUID transferId);

    boolean existsByDestinationTypeAndDestinationReferenceAndStatusIn(
            String destinationType, String destinationReference, List<String> statuses);

    @Query("""
            select coalesce(sum(e.amountMinor), 0)
            from AllocationEntryEntity e
            join AllocationRunEntity r on r.id = e.allocationRunId
            where e.ruleId = :ruleId and r.depositId is not null
              and e.createdAt >= :from and e.createdAt < :to
              and e.status in :statuses
            """)
    long sumAutomaticAllocatedForRule(@Param("ruleId") UUID ruleId,
            @Param("from") Instant from, @Param("to") Instant to,
            @Param("statuses") List<String> statuses);

    @Modifying
    @Query("update AllocationEntryEntity e set e.status = 'PROCESSING', e.updatedAt = CURRENT_TIMESTAMP "
            + "where e.id = :id and e.status = 'PENDING_TRANSFER'")
    int claimPendingTransfer(@Param("id") UUID id);

    @Transactional
    @Modifying
    @Query("update AllocationEntryEntity e set e.status = 'PENDING_TRANSFER', e.updatedAt = CURRENT_TIMESTAMP "
            + "where e.status = 'PROCESSING' and e.updatedAt < :cutoff")
    int resetStaleProcessing(@Param("cutoff") Instant cutoff);
}
