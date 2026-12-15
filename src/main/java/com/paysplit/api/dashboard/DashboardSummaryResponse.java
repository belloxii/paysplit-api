package com.paysplit.api.dashboard;

import com.paysplit.api.deposits.DepositResponse;
import com.paysplit.api.kyc.KycSessionResponse;
import com.paysplit.api.rules.AllocationRuleResponse;
import com.paysplit.api.salary.SalaryScheduleResponse;
import com.paysplit.api.transfers.TransferResponse;
import com.paysplit.api.user.UserProfileResponse;
import com.paysplit.api.wallet.WalletAccountResponse;
import java.util.List;

public record DashboardSummaryResponse(
        UserProfileResponse profile,
        KycSessionResponse kyc,
        List<AllocationRuleResponse> rules,
        List<DepositResponse> recentDeposits,
        List<WalletAccountResponse> wallets,
        List<TransferResponse> recentTransfers,
        SalaryScheduleResponse salarySchedule,
        long depositedMinor,
        long allocatedMinor,
        List<MonthlyCashFlowResponse> monthlyFlow
) {}
