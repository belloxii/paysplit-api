package com.paysplit.api.wallet;

import com.paysplit.api.user.AppUserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class WalletStatementService {
    private final AppUserRepository users;
    private final WalletAccountRepository accounts;
    private final WalletLedgerEntryRepository ledger;
    public WalletStatementService(AppUserRepository users, WalletAccountRepository accounts,
            WalletLedgerEntryRepository ledger) {
        this.users = users; this.accounts = accounts; this.ledger = ledger;
    }

    @Transactional(readOnly = true)
    public String csv(String email, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to) || to.isAfter(LocalDate.now(ZoneOffset.UTC))
                || from.plusDays(366).isBefore(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Choose a valid statement date range of no more than 366 days.");
        }
        UUID userId = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)).getId();
        Map<UUID, String> walletNames = accounts.findAllByUserIdOrderByCreatedAtAsc(userId).stream()
                .collect(Collectors.toMap(WalletAccountEntity::getId, WalletAccountEntity::getName));
        var rows = ledger.findAllByUserIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                userId, from.atStartOfDay(ZoneOffset.UTC).toInstant(),
                to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
        StringBuilder csv = new StringBuilder("Date,Wallet,Entry Type,Amount NGN,Reference Type,Reference,Description\n");
        for (WalletLedgerEntryEntity row : rows) {
            csv.append(escape(row.getCreatedAt().toString())).append(',')
                    .append(escape(walletNames.getOrDefault(row.getWalletAccountId(), "Wallet"))).append(',')
                    .append(escape(row.getEntryType())).append(',')
                    .append(BigDecimal.valueOf(row.getAmountMinor(), 2).toPlainString()).append(',')
                    .append(escape(row.getReferenceType())).append(',')
                    .append(escape(row.getReferenceId().toString())).append(',')
                    .append(escape(row.getDescription())).append('\n');
        }
        return csv.toString();
    }

    private String escape(String value) {
        String safe = value == null ? "" : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
