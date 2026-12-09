package com.paysplit.api.salary;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SalaryReminderScheduler {
    private static final Logger log = LoggerFactory.getLogger(SalaryReminderScheduler.class);

    private final SalaryReminderService reminders;

    public SalaryReminderScheduler(SalaryReminderService reminders) {
        this.reminders = reminders;
    }

    @Scheduled(
            fixedDelayString = "${app.salary.reminder-interval-ms:3600000}",
            initialDelayString = "${app.salary.reminder-initial-delay-ms:30000}"
    )
    public void checkDuePaydays() {
        try {
            int created = reminders.notifyDuePaydays();
            if (created > 0) {
                log.info("Created {} due-payday reminder(s)", created);
            }
        } catch (RuntimeException exception) {
            log.error("Due-payday reminder check failed; it will be retried on the next poll", exception);
        }
    }
}
