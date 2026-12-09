package com.paysplit.api.deposits;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DepositRepository extends JpaRepository<DepositEntity, UUID> {
    Optional<DepositEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
    Optional<DepositEntity> findByIdAndUserId(UUID id, UUID userId);
    Optional<DepositEntity> findBySourceAndExternalReference(String source, String externalReference);
    List<DepositEntity> findAllByUserIdOrderByReceivedAtDesc(UUID userId);
    long countBySourceAndStatus(String source, String status);

    @Query("select coalesce(sum(d.amountMinor), 0) from DepositEntity d where d.source = :source and d.status = :status")
    long sumAmountMinorBySourceAndStatus(@Param("source") String source, @Param("status") String status);
}
