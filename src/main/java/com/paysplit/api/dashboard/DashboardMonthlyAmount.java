package com.paysplit.api.dashboard;

/** A database-aggregated monthly amount used by the dashboard cash-flow chart. */
public interface DashboardMonthlyAmount {
    String getMonth();
    Long getAmountMinor();
}
