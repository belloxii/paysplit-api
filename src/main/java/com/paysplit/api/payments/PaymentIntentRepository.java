package com.paysplit.api.payments;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentIntentRepository extends JpaRepository<PaymentIntentEntity, UUID> {
    Optional<PaymentIntentEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
    Optional<PaymentIntentEntity> findByTxRefAndUserId(String txRef, UUID userId);
    Optional<PaymentIntentEntity> findByTxRef(String txRef);
    long countByStatus(String status);
    Page<PaymentIntentEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);
    Page<PaymentIntentEntity> findAllByStatusIgnoreCaseOrderByCreatedAtDesc(String status, Pageable pageable);\n    Page<PaymentIntentEntity> findAllByAdminInitiatedByIsNotNullOrderByCreatedAtDesc(Pageable pageable);
}
