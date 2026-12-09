package com.paysplit.api.payments;
import org.springframework.boot.context.properties.ConfigurationProperties;
@ConfigurationProperties(prefix="app.flutterwave")
public record FlutterwaveProperties(String secretKey, String webhookHash, String redirectUrl, String frontendUrl) {}
