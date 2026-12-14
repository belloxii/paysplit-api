package com.paysplit.api.payments;

import com.fasterxml.jackson.databind.JsonNode;
import com.paysplit.api.transfers.FlutterwaveTransferService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/webhooks/flutterwave")
public class FlutterwaveWebhookController {
    private final FlutterwavePaymentService payments;
    private final FlutterwaveTransferService transfers;
    private final String webhookSecretHash;

    public FlutterwaveWebhookController(FlutterwavePaymentService payments,
            FlutterwaveTransferService transfers,
            @Value("${app.flutterwave.webhook-secret-hash:}") String webhookSecretHash) {
        this.payments = payments; this.transfers = transfers; this.webhookSecretHash = webhookSecretHash;
    }

    @PostMapping
    public ResponseEntity<Map<String, Boolean>> receive(
            @RequestHeader(name = "verif-hash", required = false) String signature,
            @RequestBody JsonNode payload) {
        if (webhookSecretHash == null || webhookSecretHash.isBlank()
                || signature == null
                || !MessageDigest.isEqual(webhookSecretHash.getBytes(StandardCharsets.UTF_8),
                        signature.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid Flutterwave webhook signature.");
        }
        JsonNode data = payload.path("data");
        long transactionId = data.path("id").asLong(0);
        String event = payload.path("event").asText("");
        if (transactionId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook transaction details are incomplete.");
        }
        if ("charge.completed".equalsIgnoreCase(event)) {
            String txRef = data.path("tx_ref").asText("");
            if (txRef.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payment reference is missing.");
            payments.verifyWebhook(txRef, transactionId);
        } else if ("transfer.completed".equalsIgnoreCase(event)) {
            String reference = data.path("reference").asText("");
            if (reference.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Transfer reference is missing.");
            transfers.verifyWebhook(reference, transactionId);
        }
        return ResponseEntity.ok(Map.of("received", true));
    }
}
