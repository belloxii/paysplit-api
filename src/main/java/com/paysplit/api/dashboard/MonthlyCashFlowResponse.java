package com.paysplit.api.dashboard;

public record MonthlyCashFlowResponse(String key, String label, long incoming, long outgoing) {}
