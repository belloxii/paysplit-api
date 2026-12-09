package com.paysplit.api.admin;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.deposits.DepositRepository;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.payments.VirtualAccountRepository;
import com.paysplit.api.transfers.TransferRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.wallet.WalletAccountRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminService {
    private final AppUserRepository users;
    private final KycSessionRepository kyc;
    private final DepositRepository deposits;
    private final TransferRepository transfers;
    private final VirtualAccountRepository virtualAccounts;
    private final WalletAccountRepository wallets;
    private final AuditEventService audit;

    public AdminService(AppUserRepository users, KycSessionRepository kyc,
            DepositRepository deposits, TransferRepository transfers,
            VirtualAccountRepository virtualAccounts, WalletAccountRepository wallets,
            AuditEventService audit) {
        this.users = users;
        this.kyc = kyc;
        this.deposits = deposits;
        this.transfers = transfers;
        this.virtualAccounts = virtualAccounts;
        this.wallets = wallets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Overview overview() {
        long total = users.count();
        long approved = kyc.countDistinctUsersByStatus("APPROVED");
        return new Overview(total, approved, Math.max(0, total - approved),
                deposits.countBySourceAndStatus("FLUTTERWAVE", "SUCCESSFUL"),
                deposits.sumAmountMinorBySourceAndStatus("FLUTTERWAVE", "SUCCESSFUL"),
                transfers.countByStatus("PENDING") + transfers.countByStatus("PENDING_REVIEW"),
                transfers.countByStatus("FAILED"));
    }

    @Transactional(readOnly = true)
    public UserPage users(String query, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Page must be zero or greater and size must be between 1 and 100.");
        }
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        String term = query == null ? "" : query.trim();
        Page<AppUser> result = term.isBlank()
                ? users.findAll(pageable)
                : users.findByEmailContainingIgnoreCaseOrFullNameContainingIgnoreCase(term, term, pageable);
        List<UserSummary> content = result.getContent().stream().map(this::summary).toList();
        return new UserPage(content, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
    public UserDetail userDetail(String adminEmail, UUID userId) {
        AppUser adminUser = users.findByEmailIgnoreCase(adminEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        AppUser user = users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found."));
        audit.record(adminUser.getId(), "USER", userId, "ADMIN_USER_VIEWED",
                Map.of("targetUserId", userId.toString()));
        List<DepositSummary> recentDeposits = deposits.findAllByUserIdOrderByReceivedAtDesc(userId)
                .stream().limit(10)
                .map(d -> new DepositSummary(d.getId(), d.getAmountMinor(), d.getCurrency(),
                        d.getSource(), d.getStatus(), d.getReceivedAt())).toList();
        List<TransferSummary> recentTransfers = transfers.findAllByUserIdOrderByCreatedAtDesc(userId)
                .stream().limit(10)
                .map(t -> new TransferSummary(t.getId(), t.getAmountMinor(), t.getCurrency(),
                        t.getStatus(), t.getReference(), t.getCreatedAt())).toList();
        List<WalletSummary> walletSummaries = wallets.findAllByUserIdOrderByCreatedAtAsc(userId)
                .stream().map(w -> new WalletSummary(w.getId(), w.getName(), w.getType(),
                        w.getCurrency(), w.getBalanceMinor())).toList();
        return new UserDetail(summary(user), recentDeposits, recentTransfers, walletSummaries);
    }

    private UserSummary summary(AppUser user) {
        String status = kyc.findFirstByUserIdOrderByCreatedAtDesc(user.getId())
                .map(session -> session.getStatus()).orElse("NOT_STARTED");
        return new UserSummary(user.getId(), user.getFullName(), user.getEmail(),
                user.getCreatedAt(), status, virtualAccounts.countByUserId(user.getId()) > 0);
    }

    public record Overview(long totalUsers, long approvedUsers, long unverifiedUsers,
            long successfulDeposits, long verifiedSalaryTotalMinor,
            long pendingTransfers, long failedTransfers) {}
    public record UserSummary(UUID id, String fullName, String email, Instant createdAt,
            String kycStatus, boolean temporaryFundingAccountRecordExists) {}
    public record UserPage(List<UserSummary> content, int page, int size,
            long totalElements, int totalPages) {}
    public record DepositSummary(UUID id, long amountMinor, String currency, String source,
            String status, Instant receivedAt) {}
    public record TransferSummary(UUID id, long amountMinor, String currency, String status,
            String reference, Instant createdAt) {}
    public record WalletSummary(UUID id, String name, String type, String currency, long balanceMinor) {}
    public record UserDetail(UserSummary user, List<DepositSummary> recentDeposits,
            List<TransferSummary> recentTransfers, List<WalletSummary> wallets) {}
}
