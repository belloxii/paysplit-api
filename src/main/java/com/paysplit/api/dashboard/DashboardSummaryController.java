package com.paysplit.api.dashboard;

import com.paysplit.api.deposits.DepositRepository;
import com.paysplit.api.deposits.DepositService;
import com.paysplit.api.kyc.DojahKycService;
import com.paysplit.api.kyc.KycSessionResponse;
import com.paysplit.api.rules.AllocationRuleService;
import com.paysplit.api.salary.SalaryCycleService;
import com.paysplit.api.transfers.FlutterwaveTransferService;
import com.paysplit.api.transfers.TransferRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.user.UserProfileService;
import com.paysplit.api.wallet.WalletService;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardSummaryController {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Africa/Lagos");

    private final AppUserRepository users;
    private final UserProfileService profiles;
    private final DojahKycService kyc;
    private final AllocationRuleService rules;
    private final DepositService deposits;
    private final DepositRepository depositRepository;
    private final com.paysplit.api.deposits.AllocationRunRepository allocationRuns;
    private final WalletService wallets;
    private final FlutterwaveTransferService transfers;
    private final TransferRepository transferRepository;
    private final SalaryCycleService salaryCycles;

    public DashboardSummaryController(AppUserRepository users, UserProfileService profiles,
            DojahKycService kyc, AllocationRuleService rules, DepositService deposits,
            DepositRepository depositRepository,
            com.paysplit.api.deposits.AllocationRunRepository allocationRuns,
            WalletService wallets, FlutterwaveTransferService transfers,
            TransferRepository transferRepository, SalaryCycleService salaryCycles) {
        this.users = users;
        this.profiles = profiles;
        this.kyc = kyc;
        this.rules = rules;
        this.deposits = deposits;
        this.depositRepository = depositRepository;
        this.allocationRuns = allocationRuns;
        this.wallets = wallets;
        this.transfers = transfers;
        this.transferRepository = transferRepository;
        this.salaryCycles = salaryCycles;
    }

    @GetMapping("/summary")
    @Transactional(readOnly = true)
    public DashboardSummaryResponse summary(@AuthenticationPrincipal UserDetails principal) {
        String email = principal.getUsername();
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        KycSessionResponse kycSession;
        try {
            kycSession = kyc.current(email);
        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode() != HttpStatus.NOT_FOUND) throw exception;
            kycSession = null;
        }

        YearMonth currentMonth = YearMonth.now(BUSINESS_ZONE);
        YearMonth firstMonth = currentMonth.minusMonths(5);
        Instant from = firstMonth.atDay(1).atStartOfDay(BUSINESS_ZONE).toInstant();
        Map<String, Long> incomingByMonth = new HashMap<>();
        Map<String, Long> outgoingByMonth = new HashMap<>();
        depositRepository.monthlyVerifiedDeposits(user.getId(), from).forEach(row ->
                incomingByMonth.put(row.getMonth(), row.getAmountMinor() == null ? 0L : row.getAmountMinor()));
        transferRepository.monthlySuccessfulTransfers(user.getId(), from).forEach(row ->
                outgoingByMonth.put(row.getMonth(), row.getAmountMinor() == null ? 0L : row.getAmountMinor()));

        List<MonthlyCashFlowResponse> monthlyFlow = new ArrayList<>(6);
        for (int index = 0; index < 6; index++) {
            YearMonth month = firstMonth.plusMonths(index);
            String key = month.toString();
            monthlyFlow.add(new MonthlyCashFlowResponse(key,
                    month.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                    incomingByMonth.getOrDefault(key, 0L),
                    outgoingByMonth.getOrDefault(key, 0L)));
        }

        return new DashboardSummaryResponse(
                profiles.get(email),
                kycSession,
                rules.list(email),
                deposits.recent(email, 6),
                wallets.list(email),
                transfers.recent(email, 6),
                salaryCycles.getSchedule(email),
                depositRepository.sumPaidAmountMinorByUserId(user.getId()),
                allocationRuns.sumVerifiedAllocatedMinorByUserId(user.getId()),
                monthlyFlow);
    }
}
