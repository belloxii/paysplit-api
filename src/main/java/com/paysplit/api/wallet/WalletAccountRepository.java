package com.paysplit.api.wallet;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WalletAccountRepository extends JpaRepository<WalletAccountEntity, UUID> {
    Optional<WalletAccountEntity> findByUserIdAndName(UUID userId, String name);
    List<WalletAccountEntity> findAllByUserIdOrderByCreatedAtAsc(UUID userId);
}
