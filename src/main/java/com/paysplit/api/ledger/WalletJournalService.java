package com.paysplit.api.ledger;

import com.paysplit.api.deposits.DepositEntity;
import com.paysplit.api.wallet.WalletAccountEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Coordinates the double-entry journal for wallet liability movements.
 * Wallet account rows remain a transactional projection during the migration;
 * all API balance reads are sourced from posted journal entries.
 */
@Service
public class WalletJournalService {
    private final LedgerAccountRepository accounts;
    private final JournalEntryRepository entries;
    private final JournalPostingService postings;

    public WalletJournalService(LedgerAccountRepository accounts, JournalEntryRepository entries,
            JournalPostingService postings) {
        this.accounts = accounts;
        this.entries = entries;
        this.postings = postings;
    }

    @Transactional
    public void postDeposit(DepositEntity deposit, WalletAccountEntity available) {
        LedgerAccountEntity clearing = systemAccount(
                "FLUTTERWAVE".equalsIgnoreCase(deposit.getSource())
                        ? "ASSET:FLUTTERWAVE_COLLECTION_CLEARING:" + deposit.getCurrency()
                        : "ASSET:DEMO_DEPOSIT_CLEARING",
                deposit.getCurrency());
        postings.post(new JournalPostingRequest("deposit:" + deposit.getId() + ":journal",
                "DEPOSIT", deposit.getId(), deposit.getCurrency(), "Verified " + deposit.getSource() + " deposit",
                List.of(new JournalLine(clearing.getId(), "DEBIT", deposit.getAmountMinor()),
                        new JournalLine(walletAccount(available).getId(), "CREDIT", deposit.getAmountMinor()))));
    }

    @Transactional
    public void move(String key, String referenceType, UUID referenceId, WalletAccountEntity from,
            WalletAccountEntity to, long amountMinor, String description) {
        if (amountMinor <= 0) return;
        postings.post(new JournalPostingRequest("wallet-move:" + key, referenceType, referenceId,
                from.getCurrency(), description,
                List.of(new JournalLine(walletAccount(from).getId(), "DEBIT", amountMinor),
                        new JournalLine(walletAccount(to).getId(), "CREDIT", amountMinor))));
    }

    @Transactional
    public void reserveTransfer(UUID transferId, WalletAccountEntity source, long amountMinor) {
        LedgerAccountEntity payable = systemAccount("LIABILITY:FLUTTERWAVE_PAYOUTS_PAYABLE:" + source.getCurrency(), source.getCurrency());
        postings.post(new JournalPostingRequest("transfer:" + transferId + ":reserve",
                "PAYOUT_RESERVATION", transferId, source.getCurrency(), "Reserve funds for bank payout",
                List.of(new JournalLine(walletAccount(source).getId(), "DEBIT", amountMinor),
                        new JournalLine(payable.getId(), "CREDIT", amountMinor))));
    }

    @Transactional
    public void settleTransfer(UUID transferId, long amountMinor) {
        LedgerAccountEntity payable = systemAccount("LIABILITY:FLUTTERWAVE_PAYOUTS_PAYABLE:NGN", "NGN");
        LedgerAccountEntity clearing = systemAccount("ASSET:FLUTTERWAVE_PAYOUT_CLEARING", "NGN");
        postings.post(new JournalPostingRequest("transfer:" + transferId + ":settle",
                "PAYOUT_SETTLEMENT", transferId, "NGN", "Settle successful Flutterwave payout",
                List.of(new JournalLine(payable.getId(), "DEBIT", amountMinor),
                        new JournalLine(clearing.getId(), "CREDIT", amountMinor))));
    }

    @Transactional
    public void refundTransfer(UUID transferId, WalletAccountEntity target, long amountMinor) {
        LedgerAccountEntity payable = systemAccount("LIABILITY:FLUTTERWAVE_PAYOUTS_PAYABLE:" + target.getCurrency(), target.getCurrency());
        postings.post(new JournalPostingRequest("transfer:" + transferId + ":refund",
                "PAYOUT_REFUND", transferId, target.getCurrency(), "Reverse failed bank payout reservation",
                List.of(new JournalLine(payable.getId(), "DEBIT", amountMinor),
                        new JournalLine(walletAccount(target).getId(), "CREDIT", amountMinor))));
    }

    @Transactional(readOnly = true)
    public long balanceMinor(WalletAccountEntity wallet) {
        var account = accounts.findByWalletAccountId(wallet.getId());
        if (account.isEmpty()) {
            // Newly created empty savings wallets have no journal activity yet.
            // A non-zero legacy projection without a mapping is corruption and must fail closed.
            if (wallet.getBalanceMinor() != 0) {
                throw new IllegalStateException("Wallet account has a non-zero balance but no ledger mapping: "
                        + wallet.getId());
            }
            return 0L;
        }
        return entries.calculateWalletLiabilityBalance(wallet.getId(), wallet.getCurrency());
    }

    private LedgerAccountEntity walletAccount(WalletAccountEntity wallet) {
        return accounts.findByWalletAccountId(wallet.getId()).orElseGet(() ->
                accounts.save(new LedgerAccountEntity(UUID.randomUUID(), "WALLET:" + wallet.getId(),
                        wallet.getName() + " wallet", "LIABILITY", wallet.getCurrency(), wallet.getId(), false)));
    }

    private LedgerAccountEntity systemAccount(String code, String currency) {
        return accounts.findByAccountCodeAndCurrency(code, currency)
                .orElseThrow(() -> new IllegalStateException(
                        "Missing system ledger account " + code + " for " + currency
                                + ". Apply the latest database migrations before posting money movements."));
    }
}
