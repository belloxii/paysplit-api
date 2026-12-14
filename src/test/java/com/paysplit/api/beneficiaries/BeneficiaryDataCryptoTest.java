package com.paysplit.api.beneficiaries;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class BeneficiaryDataCryptoTest {
    @Test
    void encryptsAndDecryptsAccountNumberAndUsesDeterministicKeyedHash() {
        String encryptionKey = Base64.getEncoder().encodeToString(new byte[32]);
        byte[] hashBytes = new byte[32];
        hashBytes[0] = 1;
        String hashKey = Base64.getEncoder().encodeToString(hashBytes);
        BeneficiaryDataCrypto crypto = new BeneficiaryDataCrypto(encryptionKey, hashKey);

        String accountNumber = "0123456789";
        String encrypted = crypto.encrypt(accountNumber);

        assertNotEquals(accountNumber, encrypted);
        assertEquals(accountNumber, crypto.decrypt(encrypted));
        assertEquals(crypto.hash(accountNumber), crypto.hash(accountNumber));
        assertNotEquals(crypto.hash(accountNumber), crypto.hash("9876543210"));
    }
}
