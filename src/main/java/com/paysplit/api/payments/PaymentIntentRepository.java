package com.paysplit.api.payments;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentIntentRepository extends JpaRepository<PaymentIntentEntity, UUID> {
    Optional<PaymentIntentEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
    Optional<PaymentIntentEntity> findByTxRefAndUserId(String txRef, UUID userId);
    Optional<PaymentIntentEntity> findByTxRef(String txRef);
}
