package com.paysplit.api.wallet;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SavingsWalletMetadataRepository extends JpaRepository<SavingsWalletMetadataEntity, UUID> {
    List<SavingsWalletMetadataEntity> findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(UUID userId);
    Optional<SavingsWalletMetadataEntity> findByWalletAccountIdAndUserIdAndArchivedFalse(UUID walletAccountId, UUID userId);
    boolean existsByWalletAccountIdAndUserIdAndArchivedFalse(UUID walletAccountId, UUID userId);
}
