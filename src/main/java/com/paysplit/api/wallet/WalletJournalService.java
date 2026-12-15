package com.paysplit.api.wallet;

import com.paysplit.api.ledger.JournalLine;
import com.paysplit.api.ledger.JournalPostingRequest;
import com.paysplit.api.ledger.JournalPostingService;
import com.paysplit.api.ledger.LedgerAccountEntity;
import com.paysplit.api.ledger.LedgerAccountRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns each wallet money movement into one balanced journal, inside the caller's
 * transaction. Customer wallets are liabilities: a CREDIT raises the balance.
 */
@Service
public class WalletJournalService {
    static final String CLEARING = "ASSET:FLUTTERWAVE_COLLECTION_CLEARING";
    static final String PAYABLE = "LIABILITY:FLUTTERWAVE_PAYOUTS_PAYABLE";
    private static final String CURRENCY = "NGN";

    private final JournalPostingService postings;
    private final LedgerAccountRepository accounts;

    public WalletJournalService(JournalPostingService postings, LedgerAccountRepository accounts) {
        this.postings = postings;
        this.accounts = accounts;
    }

    @Transactional
    public void collection(WalletAccountEntity wallet, UUID depositId, long amountMinor) {
        post("deposit:" + depositId + ":collected", "DEPOSIT", depositId, "Verified collection",
                system(CLEARING, "Flutterwave collection clearing", "ASSET"), walletLedger(wallet), amountMinor);
    }

    @Transactional
    public void move(WalletAccountEntity from, WalletAccountEntity to, String referenceType,
            UUID referenceId, String key, long amountMinor) {
        post(key, referenceType, referenceId, "Move between wallets",
                walletLedger(from), walletLedger(to), amountMinor);
    }

    @Transactional
    public void reserve(WalletAccountEntity wallet, UUID transferId, long amountMinor) {
        post("transfer:" + transferId + ":reserve", "TRANSFER", transferId, "Reserve bank transfer",
                walletLedger(wallet), payable(), amountMinor);
    }

    @Transactional
    public void refund(WalletAccountEntity wallet, UUID transferId, long amountMinor) {
        post("transfer:" + transferId + ":refund", "TRANSFER", transferId, "Refund failed bank transfer",
                payable(), walletLedger(wallet), amountMinor);
    }

    @Transactional
    public void settle(UUID transferId, long amountMinor) {
        post("transfer:" + transferId + ":settle", "TRANSFER", transferId, "Bank transfer completed",
                payable(), system(CLEARING, "Flutterwave collection clearing", "ASSET"), amountMinor);
    }

    private void post(String key, String referenceType, UUID referenceId, String description,
            UUID debitAccount, UUID creditAccount, long amountMinor) {
        postings.post(new JournalPostingRequest(key, referenceType, referenceId, CURRENCY, description,
                List.of(new JournalLine(debitAccount, "DEBIT", amountMinor),
                        new JournalLine(creditAccount, "CREDIT", amountMinor))));
    }

    private UUID payable() {
        return system(PAYABLE, "Flutterwave payouts payable", "LIABILITY");
    }

    private UUID walletLedger(WalletAccountEntity wallet) {
        return accounts.findByWalletAccountId(wallet.getId())
                .orElseGet(() -> accounts.save(new LedgerAccountEntity("WALLET:" + wallet.getId(),
                        wallet.getName() + " wallet", "LIABILITY", CURRENCY, wallet.getId(), false)))
                .getId();
    }

    private UUID system(String prefix, String name, String type) {
        String code = prefix + ":" + CURRENCY;
        return accounts.findByAccountCodeAndCurrency(code, CURRENCY)
                .orElseGet(() -> accounts.save(new LedgerAccountEntity(code, name, type, CURRENCY, null, true)))
                .getId();
    }
}
