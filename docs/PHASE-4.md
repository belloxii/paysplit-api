# Phase 4 — payday reminders and automation guardrails

## Purpose

Phase 4 adds a durable reminder workflow around the salary schedules introduced in Phase 3. It closes the gap between an expected payday and a verified incoming payment without treating a calendar date as proof that money has arrived.

## Delivered

- A scheduled backend poll checks active salary schedules whose expected payday is today or earlier in the Africa/Lagos business timezone.
- Each schedule stores the last payday date for which a reminder was sent.
- A reminder is created once per expected payday and appears in the existing in-app notification centre.
- A PostgreSQL pessimistic row lock serialises reminder processing across concurrent application instances.
- A partial index supports efficient lookup of active due schedules.
- Poll interval and initial delay are configurable through `APP_SALARY_REMINDER_INTERVAL_MS` and `APP_SALARY_REMINDER_INITIAL_DELAY_MS`.
- Unit tests cover due reminders and repeat suppression.

## Financial behaviour

The scheduler is a reminder mechanism, not a payment or allocation trigger.

- It never creates a deposit, credits a wallet, executes an allocation, or initiates a bank transfer.
- The existing Flutterwave server-side verification remains the source of truth for incoming funds.
- A verified Flutterwave deposit triggers the existing automatic allocation flow and payout queue.
- Manual salary-cycle execution remains an explicit user action protected by the Phase 3 idempotency rules.
- Simulated deposits remain non-funded and cannot trigger real wallet movements.

This preserves the assessment requirement that PaySplit must split incoming salary while preventing a calendar event from creating or moving money that has not been received.

## Configuration

| Variable | Default | Purpose |
|---|---:|---|
| `APP_SALARY_REMINDER_INTERVAL_MS` | `3600000` | Poll interval (one hour) |
| `APP_SALARY_REMINDER_INITIAL_DELAY_MS` | `30000` | Delay after application startup |

No new provider credentials are required. Reminders use the existing authenticated in-app notifications API.

## Migration

Flyway migration `V16__salary_payday_reminders.sql` adds `last_reminded_pay_date` and a partial index over active schedules.

## Not included

- Calendar-triggered allocation or bank transfers without a verified pay-in.
- Email or SMS delivery; notifications remain in-app.
- Production activation of Flutterwave or Dojah.
- A claim that provider sandbox round trips have passed; these still require the user's own sandbox credentials and webhook setup.

## Verification

Run the backend test suite and container build before merging:

```bash
mvn -B verify
docker build -t paysplit-api:ci .
```
