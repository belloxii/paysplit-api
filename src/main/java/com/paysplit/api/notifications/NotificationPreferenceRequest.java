package com.paysplit.api.notifications;

public record NotificationPreferenceRequest(boolean inAppEnabled, boolean emailEnabled, boolean smsEnabled) {}
