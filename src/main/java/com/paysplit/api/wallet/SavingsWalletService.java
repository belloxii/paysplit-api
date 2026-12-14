package com.paysplit.api.wallet;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.rules.AllocationRuleRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SavingsWalletService {
    private final AppUserRepository users;
    private final WalletAccountRepository accounts;
    private final SavingsWalletMetadataRepository metadata;
    private final AllocationRuleRepository rules;
    private final AuditEventService audit;
    private final WalletLedgerEntryRepository ledger;
    private final com.paysplit.api.ledger.WalletJournalService journal;

    public SavingsWalletService(AppUserRepository users, WalletAccountRepository accounts,
            SavingsWalletMetadataRepository metadata, AllocationRuleRepository rules, AuditEventService audit,
            WalletLedgerEntryRepository ledger, com.paysplit.api.ledger.WalletJournalService journal) {
        this.users = users; this.accounts = accounts; this.metadata = metadata; this.rules = rules;
        this.audit = audit; this.ledger = ledger; this.journal = journal;
    }

    @Transactional(readOnly = true)
    public List<SavingsWalletResponse> list(String email) {
        UUID userId = user(email).getId();
        return metadata.findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId).stream()
                .map(item -> response(ownedAccount(item.getWalletAccountId(), userId), item)).toList();
    }

    @Transactional(readOnly = true)
    public List<WalletActivityResponse> activity(String email, UUID walletId) {
        UUID userId = user(email).getId();
        ownedMetadata(walletId, userId);
        ownedAccount(walletId, userId);
        return ledger.findTop100ByUserIdAndWalletAccountIdOrderByCreatedAtDesc(userId, walletId).stream()
                .map(WalletActivityResponse::from).toList();
    }

    @Transactional
    public SavingsWalletResponse create(String email, SavingsWalletRequest request) {
        UUID userId = user(email).getId();
        validate(request);
        String name = request.name().trim();
        if (accounts.findByUserIdAndName(userId, name).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A wallet with this name already exists.");
        }
        WalletAccountEntity account = accounts.save(new WalletAccountEntity(userId, name, "SAVINGS"));
        SavingsWalletMetadataEntity item = metadata.save(new SavingsWalletMetadataEntity(account.getId(), userId,
                request.category().trim().toUpperCase(java.util.Locale.ROOT), request.targetMinor(), clean(request.description())));
        audit.record(userId, "WALLET", account.getId(), "SAVINGS_WALLET_CREATED",
                Map.of("name", name, "category", item.getCategory()));
        return response(account, item);
    }

    @Transactional
    public SavingsWalletResponse update(String email, UUID walletId, SavingsWalletRequest request) {
        UUID userId = user(email).getId();
        validate(request);
        SavingsWalletMetadataEntity item = ownedMetadata(walletId, userId);
        WalletAccountEntity account = ownedAccount(walletId, userId);
        String name = request.name().trim();
        accounts.findByUserIdAndName(userId, name).filter(other -> !other.getId().equals(walletId))
                .ifPresent(other -> { throw new ResponseStatusException(HttpStatus.CONFLICT, "A wallet with this name already exists."); });
        account.rename(name);
        item.update(request.category().trim().toUpperCase(java.util.Locale.ROOT), request.targetMinor(), clean(request.description()));
        audit.record(userId, "WALLET", walletId, "SAVINGS_WALLET_UPDATED",
                Map.of("name", name, "category", item.getCategory()));
        return SavingsWalletResponse.from(account, item);
    }

    @Transactional
    public void archive(String email, UUID walletId) {
        UUID userId = user(email).getId();
        SavingsWalletMetadataEntity item = ownedMetadata(walletId, userId);
        WalletAccountEntity wallet = ownedAccount(walletId, userId);
        if (journal.balanceMinor(wallet) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Move or allocate the remaining wallet balance before archiving this wallet.");
        }
        boolean linked = rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(userId).stream()
                .anyMatch(rule -> "WALLET".equalsIgnoreCase(rule.getDestinationType())
                        && walletId.toString().equals(rule.getDestinationReference()));
        if (linked) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Remove or reassign the wallet's allocation rule before archiving it.");
        item.archive();
        audit.record(userId, "WALLET", walletId, "SAVINGS_WALLET_ARCHIVED",
                Map.of("name", wallet.getName()));
    }

    private SavingsWalletResponse response(WalletAccountEntity account, SavingsWalletMetadataEntity item) {
        return new SavingsWalletResponse(account.getId(), account.getName(), item.getCategory(),
                account.getCurrency(), journal.balanceMinor(account), item.getTargetMinor(),
                item.getDescription(), item.isArchived(), item.getCreatedAt(), item.getUpdatedAt());
    }

    private void validate(SavingsWalletRequest request) {
        if (request.targetMinor() != null && request.targetMinor() <= 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Wallet target must be greater than zero.");
    }
    private AppUser user(String email) {
        return users.findByEmailIgnoreCase(email).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
    private WalletAccountEntity ownedAccount(UUID id, UUID userId) {
        WalletAccountEntity account = accounts.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Savings wallet not found."));
        if (!"SAVINGS".equalsIgnoreCase(account.getType()))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Savings wallet not found.");
        return account;
    }
    private SavingsWalletMetadataEntity ownedMetadata(UUID id, UUID userId) {
        return metadata.findByWalletAccountIdAndUserIdAndArchivedFalse(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Savings wallet not found."));
    }
    private String clean(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}