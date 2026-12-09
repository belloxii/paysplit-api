package com.paysplit.api.wallet;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.deposits.AllocationEntryEntity;
import com.paysplit.api.deposits.AllocationRunEntity;
import com.paysplit.api.deposits.DepositEntity;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class WalletService {
    private final AppUserRepository users;
    private final WalletAccountRepository accounts;
    private final WalletLedgerEntryRepository ledger;
    private final AuditEventService auditEvents;

    public WalletService(AppUserRepository users, WalletAccountRepository accounts,
            WalletLedgerEntryRepository ledger, AuditEventService auditEvents) {
        this.users = users; this.accounts = accounts; this.ledger = ledger; this.auditEvents = auditEvents;
    }

    @Transactional
    public void postVerifiedDeposit(UUID userId, DepositEntity deposit,
            AllocationRunEntity run, List<AllocationEntryEntity> allocations) {
        WalletAccountEntity available = account(userId, "Available", "AVAILABLE");
        available.credit(deposit.getAmountMinor());
        ledger.save(new WalletLedgerEntryEntity(userId, available.getId(), "CREDIT",
                deposit.getAmountMinor(), "DEPOSIT", deposit.getId(),
                "deposit:" + deposit.getId() + ":available-credit", "Verified Flutterwave deposit"));

        for (AllocationEntryEntity allocation : allocations) {
            if (allocation.getAmountMinor() <= 0) continue;
            String name = allocation.getDestinationName() == null ? "Savings" : allocation.getDestinationName().trim();
            if (name.length() > 88) name = name.substring(0, 88);
            WalletAccountEntity savings = account(userId, "Savings · " + name, "SAVINGS");
            available.debit(allocation.getAmountMinor());
            savings.credit(allocation.getAmountMinor());
            ledger.save(new WalletLedgerEntryEntity(userId, available.getId(), "DEBIT",
                    allocation.getAmountMinor(), "ALLOCATION", allocation.getId(),
                    "deposit:" + deposit.getId() + ":allocation:" + allocation.getId() + ":debit",
                    "Move funds into savings allocation"));
            ledger.save(new WalletLedgerEntryEntity(userId, savings.getId(), "CREDIT",
                    allocation.getAmountMinor(), "ALLOCATION", allocation.getId(),
                    "deposit:" + deposit.getId() + ":allocation:" + allocation.getId() + ":credit",
                    "Savings allocation from verified deposit"));
            allocation.markPosted();
        }
        run.markPosted();
        auditEvents.record(userId, "WALLET", available.getId(), "VERIFIED_DEPOSIT_POSTED",
                java.util.Map.of("depositId", deposit.getId().toString(),
                        "amountMinor", deposit.getAmountMinor(),
                        "allocatedMinor", run.getTotalAllocatedMinor(),
                        "availableMinor", run.getRemainingMinor()));
    }


    @Transactional
    public void reserveTransfer(UUID userId, UUID walletAccountId, UUID transferId, long amountMinor) {
        WalletAccountEntity account = accounts.findByIdAndUserId(walletAccountId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Wallet account not found."));
        try {
            account.debit(amountMinor);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient wallet balance.", exception);
        }
        ledger.save(new WalletLedgerEntryEntity(userId, account.getId(), "DEBIT",
                amountMinor, "TRANSFER", transferId, "transfer:" + transferId + ":reserve",
                "Reserve funds for bank transfer"));
    }

    @Transactional
    public void refundTransfer(UUID userId, UUID walletAccountId, UUID transferId, long amountMinor) {
        WalletAccountEntity account = accounts.findByIdAndUserId(walletAccountId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Wallet account not found."));
        account.credit(amountMinor);
        ledger.save(new WalletLedgerEntryEntity(userId, account.getId(), "CREDIT",
                amountMinor, "TRANSFER", transferId, "transfer:" + transferId + ":refund",
                "Refund failed bank transfer"));
    }

    @Transactional(readOnly = true)
    public List<WalletAccountResponse> list(String email) {
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return accounts.findAllByUserIdOrderByCreatedAtAsc(user.getId()).stream()
                .map(WalletAccountResponse::from).toList();
    }

    private WalletAccountEntity account(UUID userId, String name, String type) {
        return accounts.findByUserIdAndName(userId, name)
                .orElseGet(() -> accounts.save(new WalletAccountEntity(userId, name, type)));
    }
}
