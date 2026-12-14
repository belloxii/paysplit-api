package com.paysplit.api.salary;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "salary_schedule")
public class SalaryScheduleEntity {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false, unique = true) private UUID userId;
    @Column(nullable = false, length = 20) private String frequency;
    @Column(name = "next_pay_date", nullable = false) private LocalDate nextPayDate;
    @Column(name = "expected_amount_minor") private Long expectedAmountMinor;
    @Column(name = "pay_day_of_month", nullable = false) private int payDayOfMonth;
    @Column(name = "last_reminded_pay_date") private LocalDate lastRemindedPayDate;
    @Column(length = 240) private String notes;
    @Column(nullable = false) private boolean active;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    protected SalaryScheduleEntity() {}

    public SalaryScheduleEntity(UUID userId, String frequency, LocalDate nextPayDate,
            Long expectedAmountMinor, boolean active) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        update(frequency, nextPayDate, expectedAmountMinor, active);
        this.createdAt = Instant.now();
    }

    public void update(String frequency, LocalDate nextPayDate, Long expectedAmountMinor, boolean active) {
        this.frequency = frequency;
        this.nextPayDate = nextPayDate;
        this.expectedAmountMinor = expectedAmountMinor;
        this.payDayOfMonth = nextPayDate.getDayOfMonth();
        this.active = active;
        this.updatedAt = Instant.now();
    }

    public void advanceNextPayDate() {
        this.nextPayDate = switch (frequency) {
            case "WEEKLY" -> nextPayDate.plusWeeks(1);
            case "BIWEEKLY" -> nextPayDate.plusWeeks(2);
            case "MONTHLY" -> {
                java.time.YearMonth nextMonth = java.time.YearMonth.from(nextPayDate).plusMonths(1);
                yield nextMonth.atDay(Math.min(payDayOfMonth, nextMonth.lengthOfMonth()));
            }
            default -> nextPayDate.plusWeeks(1);
        };
        this.updatedAt = Instant.now();
    }

    public void markReminderSentForCurrentPayDate() {
        this.lastRemindedPayDate = this.nextPayDate;
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getFrequency() { return frequency; }
    public LocalDate getNextPayDate() { return nextPayDate; }
    public Long getExpectedAmountMinor() { return expectedAmountMinor; }
    public LocalDate getLastRemindedPayDate() { return lastRemindedPayDate; }
    public boolean isActive() { return active; }
    public void setNotes(String notes) { this.notes = notes; this.updatedAt = Instant.now(); }
    public String getNotes() { return notes; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
