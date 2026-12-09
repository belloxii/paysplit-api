package com.paysplit.api.beneficiaries;

public record ResolveBeneficiaryResponse(String bankCode, String bankName,
        String accountNumber, String accountName) {}
