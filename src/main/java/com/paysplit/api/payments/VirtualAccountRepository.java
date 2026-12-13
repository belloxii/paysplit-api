package com.paysplit.api.payments;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VirtualAccountRepository extends JpaRepository<VirtualAccountEntity, UUID> {
    Optional<VirtualAccountEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
    Optional<VirtualAccountEntity> findByTxRef(String txRef);
    boolean existsByBankNameIgnoreCaseAndAccountNumber(String bankName, String accountNumber);
    Optional<VirtualAccountEntity> findFirstByUserIdAndAccountTypeOrderByCreatedAtDesc(UUID userId, String accountType);
    List<VirtualAccountEntity> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
    long countByUserId(UUID userId);
}
