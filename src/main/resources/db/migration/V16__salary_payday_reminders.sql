ALTER TABLE salary_schedule
    ADD COLUMN last_reminded_pay_date DATE;

CREATE INDEX idx_salary_schedule_due_active
    ON salary_schedule (next_pay_date)
    WHERE active = TRUE;
