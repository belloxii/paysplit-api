package com.paysplit.api.beneficiaries;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BeneficiaryRepository extends JpaRepository<BeneficiaryEntity, UUID> {
    List<BeneficiaryEntity> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
    Optional<BeneficiaryEntity> findByUserIdAndAccountHash(UUID userId, String accountHash);
    Optional<BeneficiaryEntity> findByIdAndUserId(UUID id, UUID userId);
}
