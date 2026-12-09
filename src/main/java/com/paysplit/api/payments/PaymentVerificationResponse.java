package com.paysplit.api.payments;
import com.paysplit.api.deposits.DepositResponse;
public record PaymentVerificationResponse(String txRef, String status, DepositResponse deposit) {}
