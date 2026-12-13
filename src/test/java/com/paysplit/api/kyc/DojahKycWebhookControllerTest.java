package com.paysplit.api.kyc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class DojahKycWebhookControllerTest {
    private static final String SECRET = "test-dojah-webhook-secret";

    @Test
    void acceptsOnlyValidHmacSignatureOverTheExactRawPayload() throws Exception {
        DojahKycService service = mock(DojahKycService.class);
        DojahKycWebhookController controller =
                new DojahKycWebhookController(service, new ObjectMapper(), SECRET);
        byte[] body = "{\"reference_id\":\"PSKYC-test\",\"verification_status\":\"ongoing\"}"
                .getBytes(StandardCharsets.UTF_8);

        var response = controller.receive(sign(body), body);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(service).processWebhook(any(com.fasterxml.jackson.databind.JsonNode.class));
    }

    @Test
    void rejectsMissingOrInvalidSignatureBeforeParsingOrProcessingPayload() {
        DojahKycService service = mock(DojahKycService.class);
        DojahKycWebhookController controller =
                new DojahKycWebhookController(service, new ObjectMapper(), SECRET);
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);

        var error = assertThrows(ResponseStatusException.class,
                () -> controller.receive("invalid-signature", body));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        verify(service, never()).processWebhook(any());
    }

    private String sign(byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(body));
    }
}
