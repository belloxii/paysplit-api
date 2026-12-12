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

    List<AllocationEntryEntity> findTop50ByStatusAndDestinationTypeOrderByCreatedAtAsc(
            String status, String destinationType);

    Optional<AllocationEntryEntity> findByTransferId(UUID transferId);

    boolean existsByDestinationTypeAndDestinationReferenceAndStatusIn(
            String destinationType, String destinationReference, List<String> statuses);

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
