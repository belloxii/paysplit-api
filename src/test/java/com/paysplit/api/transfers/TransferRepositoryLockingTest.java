package com.paysplit.api.transfers;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.LockModeType;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Lock;

class TransferRepositoryLockingTest {

    @Test
    void transferLookupUsedForWebhookReconciliationRequiresWriteLock() throws Exception {
        Method lookup = TransferRepository.class.getMethod("findByReference", String.class);

        assertThat(lookup.getAnnotation(Lock.class)).isNotNull();
        assertThat(lookup.getAnnotation(Lock.class).value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
    }
}
