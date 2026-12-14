package com.paysplit.api.auth;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AccountActionTokenTest {
    @Test void tokenIsUsableOnlyForItsPurposeBeforeExpiryAndBeforeConsumption() {
        var token=new AccountActionTokenEntity(java.util.UUID.randomUUID(), "a".repeat(64),
                "PASSWORD_RESET", Instant.now().plusSeconds(60));
        assertTrue(token.isUsable("PASSWORD_RESET", Instant.now()));
        assertFalse(token.isUsable("EMAIL_VERIFICATION", Instant.now()));
        token.consume();
        assertFalse(token.isUsable("PASSWORD_RESET", Instant.now()));
    }
}
