package com.paysplit.api.salary;

import com.paysplit.api.notifications.NotificationService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SalaryReminderService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Africa/Lagos");

    private final SalaryScheduleRepository schedules;
    private final NotificationService notifications;

    public SalaryReminderService(SalaryScheduleRepository schedules, NotificationService notifications) {
        this.schedules = schedules;
        this.notifications = notifications;
    }

    /**
     * Creates one in-app reminder for each active schedule whose expected payday
     * has arrived. The row lock and persisted reminder date make this safe when
     * multiple application instances poll at the same time.
     *
     * This method deliberately does not create a deposit, allocate funds or
     * initiate a transfer. A verified provider pay-in remains the funding event.
     */
    @Transactional
    public int notifyDuePaydays() {
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        List<SalaryScheduleEntity> dueSchedules = schedules.findDueForUpdate(today);
        int remindersCreated = 0;

        for (SalaryScheduleEntity schedule : dueSchedules) {
            LocalDate expectedPayDate = schedule.getNextPayDate();
            if (expectedPayDate.equals(schedule.getLastRemindedPayDate())) {
                continue;
            }

            notifications.create(
                    schedule.getUserId(),
                    "SALARY_PAYDAY_DUE",
                    "Expected payday reached",
                    "Your expected payday (" + expectedPayDate
                            + ") has arrived. PaySplit will allocate funds only after a verified "
                            + "Flutterwave deposit is received. This reminder does not move money."
            );
            schedule.markReminderSentForCurrentPayDate();
            remindersCreated++;
        }

        return remindersCreated;
    }
}
