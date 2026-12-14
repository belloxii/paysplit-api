package com.paysplit.api.kyc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.HexFormat;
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
@RequestMapping("/api/v1/webhooks/dojah/kyc")
public class DojahKycWebhookController {
    private final DojahKycService kyc;
    private final ObjectMapper objectMapper;
    private final String webhookSecret;

    public DojahKycWebhookController(DojahKycService kyc, ObjectMapper objectMapper,
            @Value("${app.dojah.webhook-secret:}") String webhookSecret) {
        this.kyc = kyc; this.objectMapper = objectMapper; this.webhookSecret = webhookSecret;
    }

    @PostMapping
    public ResponseEntity<Void> receive(
            @RequestHeader(name = "x-dojah-signature", required = false) String signature,
            @RequestBody byte[] rawBody) {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Dojah webhook secret is not configured.");
        }
        if (!validSignature(rawBody, signature)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid Dojah webhook signature.");
        }
        try {
            JsonNode payload = objectMapper.readTree(rawBody);
            kyc.processWebhook(payload);
            return ResponseEntity.ok().build();
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Dojah webhook payload.", exception);
        }
    }

    private boolean validSignature(byte[] body, String signature) {
        if (signature == null || !signature.matches("(?i)^[0-9a-f]{64}$")) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal(body);
            byte[] supplied = HexFormat.of().parseHex(signature);
            return MessageDigest.isEqual(expected, supplied);
        } catch (Exception exception) {
            return false;
        }
    }
}
