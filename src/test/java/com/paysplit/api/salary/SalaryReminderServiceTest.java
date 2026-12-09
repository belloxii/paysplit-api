package com.paysplit.api.salary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.api.notifications.NotificationService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SalaryReminderServiceTest {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Africa/Lagos");

    @Mock
    private SalaryScheduleRepository schedules;

    @Mock
    private NotificationService notifications;

    private SalaryReminderService service;

    @BeforeEach
    void setUp() {
        service = new SalaryReminderService(schedules, notifications);
    }

    @Test
    void sendsOneReminderForDueScheduleAndDoesNotRepeatIt() {
        LocalDate dueDate = LocalDate.now(BUSINESS_ZONE).minusDays(1);
        UUID userId = UUID.randomUUID();
        SalaryScheduleEntity schedule = new SalaryScheduleEntity(
                userId, "MONTHLY", dueDate, 25000000L, true);
        when(schedules.findDueForUpdate(any(LocalDate.class))).thenReturn(List.of(schedule));

        assertEquals(1, service.notifyDuePaydays());
        assertEquals(0, service.notifyDuePaydays());

        verify(notifications, times(1)).create(
                eq(userId),
                eq("SALARY_PAYDAY_DUE"),
                eq("Expected payday reached"),
                any(String.class)
        );
        assertEquals(dueDate, schedule.getLastRemindedPayDate());
    }

    @Test
    void doesNotCreateReminderForScheduleNotReturnedAsDue() {
        when(schedules.findDueForUpdate(any(LocalDate.class))).thenReturn(List.of());

        assertEquals(0, service.notifyDuePaydays());

        verify(notifications, never()).create(
                any(UUID.class), any(String.class), any(String.class), any(String.class));
    }
}
