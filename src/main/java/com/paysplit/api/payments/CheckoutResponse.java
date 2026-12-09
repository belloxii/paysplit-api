package com.paysplit.api.payments;
public record CheckoutResponse(String txRef, String checkoutUrl, String status) {}
