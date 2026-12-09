package com.paysplit.api.wallet;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WalletAccountRepository extends JpaRepository<WalletAccountEntity, UUID> {
    Optional<WalletAccountEntity> findByUserIdAndName(UUID userId, String name);
    Optional<WalletAccountEntity> findByIdAndUserId(UUID id, UUID userId);
    List<WalletAccountEntity> findAllByUserIdOrderByCreatedAtAsc(UUID userId);
}
