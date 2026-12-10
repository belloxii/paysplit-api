package com.paysplit.api.auth;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountActionTokenRepository extends JpaRepository<AccountActionTokenEntity, UUID> {
    Optional<AccountActionTokenEntity> findByTokenHash(String tokenHash);
    void deleteByUserIdAndPurpose(UUID userId, String purpose);
}