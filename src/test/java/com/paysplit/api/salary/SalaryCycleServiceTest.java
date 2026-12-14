package com.paysplit.api.salary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.api.deposits.AllocationRunEntity;
import com.paysplit.api.deposits.DepositEntity;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.wallet.ManualAllocationRequest;
import com.paysplit.api.wallet.ManualAllocationResponse;
import com.paysplit.api.wallet.WalletService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class SalaryCycleServiceTest {
    private static final String EMAIL = "salary@example.test";
    private static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");

    @Mock private AppUserRepository users;
    @Mock private SalaryScheduleRepository schedules;
    @Mock private SalaryCycleRepository cycles;
    @Mock private WalletService wallets;

    private AppUser user;
    private SalaryCycleService service;

    @BeforeEach
    void setUp() {
        user = new AppUser(EMAIL, "hash", "Salary User");
        service = new SalaryCycleService(users, schedules, cycles, wallets);
        lenient().when(users.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user));
        lenient().when(cycles.save(any(SalaryCycleEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void manualRunAdvancesMonthlyScheduleOnceAndUsesStableWalletIdempotencyKey() {
        SalaryScheduleEntity schedule = new SalaryScheduleEntity(user.getId(),
                "MONTHLY", LocalDate.of(2027, 1, 31), 250_000_00L, true);
        when(cycles.findByUserIdAndIdempotencyKey(user.getId(), "monthly-run-1"))
                .thenReturn(Optional.empty(), Optional.empty());
        when(schedules.findByUserIdForUpdate(user.getId())).thenReturn(Optional.of(schedule));
        when(wallets.executeManualAllocation(EMAIL, "salary-cycle:monthly-run-1",
                new ManualAllocationRequest(250_000_00L)))
                .thenReturn(new ManualAllocationResponse(UUID.randomUUID(), 250_000_00L,
                        200_000_00L, 50_000_00L, "COMPLETED", Instant.now(), java.util.List.of()));

        SalaryCycleResponse result = service.runNow(EMAIL, "monthly-run-1",
                new RunSalaryCycleRequest(250_000_00L));

        assertEquals(LocalDate.of(2027, 1, 31), result.cycleDate());
        assertEquals(200_000_00L, result.allocatedMinor());
        assertEquals(50_000_00L, result.remainingMinor());
        assertEquals(LocalDate.of(2027, 2, 28), schedule.getNextPayDate());
        verify(wallets, times(1)).executeManualAllocation(EMAIL, "salary-cycle:monthly-run-1",
                new ManualAllocationRequest(250_000_00L));
        verify(cycles, times(1)).save(any(SalaryCycleEntity.class));
    }

    @Test
    void repeatedManualRunReturnsPriorCycleWithoutExecutingAnotherAllocation() {
        SalaryCycleEntity existing = org.mockito.Mockito.mock(SalaryCycleEntity.class);
        when(existing.getAmountMinor()).thenReturn(75_000_00L);
        when(existing.getId()).thenReturn(UUID.randomUUID());
        when(existing.getCycleDate()).thenReturn(LocalDate.of(2027, 3, 25));
        when(existing.getExecutionType()).thenReturn("MANUAL");
        when(existing.getAllocatedMinor()).thenReturn(60_000_00L);
        when(existing.getRemainingMinor()).thenReturn(15_000_00L);
        when(existing.getStatus()).thenReturn("COMPLETED");
        when(existing.getDepositId()).thenReturn(null);
        when(existing.getManualAllocationRunId()).thenReturn(UUID.randomUUID());
        when(existing.getProcessedAt()).thenReturn(Instant.now());
        when(cycles.findByUserIdAndIdempotencyKey(user.getId(), "same-key"))
                .thenReturn(Optional.of(existing));

        SalaryCycleResponse result = service.runNow(EMAIL, "same-key",
                new RunSalaryCycleRequest(75_000_00L));

        assertEquals(60_000_00L, result.allocatedMinor());
        verify(wallets, never()).executeManualAllocation(any(), any(), any());
        verify(schedules, never()).findByUserIdForUpdate(any());
    }

    @Test
    void rejectsReusingManualRunKeyWithDifferentAmount() {
        SalaryCycleEntity existing = org.mockito.Mockito.mock(SalaryCycleEntity.class);
        when(existing.getAmountMinor()).thenReturn(75_000_00L);
        when(cycles.findByUserIdAndIdempotencyKey(user.getId(), "same-key"))
                .thenReturn(Optional.of(existing));

        assertThrows(ResponseStatusException.class, () -> service.runNow(EMAIL, "same-key",
                new RunSalaryCycleRequest(80_000_00L)));

        verify(wallets, never()).executeManualAllocation(any(), any(), any());
    }

    @Test
    void verifiedDepositCreatesOneCycleAndAdvancesOverdueScheduleOnlyOnce() {
        LocalDate overduePayDate = LocalDate.now(LAGOS).minusDays(2);
        SalaryScheduleEntity schedule = new SalaryScheduleEntity(user.getId(),
                "MONTHLY", overduePayDate, 250_000_00L, true);
        DepositEntity deposit = new DepositEntity(user.getId(), 250_000_00L,
                "NGN", "FLUTTERWAVE", "tx-ref", "flutterwave:tx-ref", "fingerprint", "SUCCESSFUL");
        AllocationRunEntity allocation = new AllocationRunEntity(deposit.getId(),
                user.getId(), 200_000_00L, 50_000_00L, "POSTED");
        SalaryCycleEntity priorCycle = org.mockito.Mockito.mock(SalaryCycleEntity.class);
        String key = "deposit:" + deposit.getId();
        when(schedules.findByUserIdForUpdate(user.getId())).thenReturn(Optional.of(schedule));
        when(cycles.findByUserIdAndIdempotencyKey(user.getId(), key))
                .thenReturn(Optional.empty(), Optional.of(priorCycle));

        service.recordVerifiedDeposit(user, deposit, allocation);
        LocalDate dateAfterFirstProcessing = schedule.getNextPayDate();
        service.recordVerifiedDeposit(user, deposit, allocation);

        assertEquals(overduePayDate.plusMonths(1), dateAfterFirstProcessing);
        assertEquals(dateAfterFirstProcessing, schedule.getNextPayDate());
        verify(cycles, times(1)).save(any(SalaryCycleEntity.class));
    }

    @Test
    void doesNotCreateSalaryCycleWhenNoActiveScheduleExists() {
        DepositEntity deposit = new DepositEntity(user.getId(), 100_000L,
                "NGN", "FLUTTERWAVE", "tx-ref", "flutterwave:tx-ref", "fingerprint", "SUCCESSFUL");
        AllocationRunEntity allocation = new AllocationRunEntity(deposit.getId(),
                user.getId(), 80_000L, 20_000L, "POSTED");
        when(schedules.findByUserIdForUpdate(user.getId())).thenReturn(Optional.empty());

        service.recordVerifiedDeposit(user, deposit, allocation);

        verify(cycles, never()).save(any(SalaryCycleEntity.class));
    }
}
