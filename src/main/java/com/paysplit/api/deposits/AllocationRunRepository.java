package com.paysplit.api.deposits;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AllocationRunRepository extends JpaRepository<AllocationRunEntity, UUID> {

    Optional<AllocationRunEntity> findByDepositId(UUID depositId);

    List<AllocationRunEntity> findAllByDepositIdIn(List<UUID> depositIds);

    @org.springframework.data.jpa.repository.Query("select coalesce(sum(r.totalAllocatedMinor), 0) "
            + "from AllocationRunEntity r join DepositEntity d on d.id = r.depositId "
            + "where d.userId = :userId and d.source in ('FLUTTERWAVE', 'FLUTTERWAVE_ADMIN_TEST') "
            + "and d.status = 'SUCCESSFUL'")
    long sumVerifiedAllocatedMinorByUserId(@org.springframework.data.repository.query.Param("userId") UUID userId);
}
