package com.paysplit.api.ledger;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerAccountRepository extends JpaRepository<LedgerAccountEntity, UUID> {
    Optional<LedgerAccountEntity> findByWalletAccountId(UUID walletAccountId);
    Optional<LedgerAccountEntity> findByAccountCodeAndCurrency(String accountCode, String currency);
}
