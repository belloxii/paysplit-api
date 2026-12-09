package com.paysplit.api.deposits;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AllocationEntryRepository extends JpaRepository<AllocationEntryEntity, UUID> {

    List<AllocationEntryEntity> findAllByAllocationRunIdOrderByCreatedAtAsc(UUID allocationRunId);
}
