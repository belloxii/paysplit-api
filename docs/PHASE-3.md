# Phase 3 — salary schedules and cycles

PaySplit Phase 3 adds expected payday planning and a durable salary-cycle execution record.

## Endpoints

All endpoints require a bearer token.

| Method | Endpoint | Behaviour |
|---|---|---|
| GET | `/api/v1/salary-schedule` | Returns the current schedule, or HTTP 204 if none exists |
| PUT | `/api/v1/salary-schedule` | Creates or updates the current user's schedule |
| GET | `/api/v1/salary-cycles` | Lists salary-cycle history |
| POST | `/api/v1/salary-cycles/run-now` | Executes a manual savings allocation using verified Available funds |

Schedule request:

```json
{
  "frequency": "MONTHLY",
  "nextPayDate": "2027-01-25",
  "expectedAmountMinor": 35000000,
  "active": true,
  "notes": "Monthly payroll"
}
```

Money values are integer kobo. `expectedAmountMinor` and `notes` are optional. Frequencies are `MONTHLY`, `BIWEEKLY` and `WEEKLY`. Dates are validated against Africa/Lagos local date. Monthly schedules preserve the configured day of month when moving across shorter months.

Manual run request:

```http
POST /api/v1/salary-cycles/run-now
Authorization: Bearer <access-token>
Idempotency-Key: salary-run-2027-01
Content-Type: application/json
```

```json
{ "amountMinor": 35000000 }
```

The endpoint requires an active schedule, sufficient Available balance and at least one enabled savings rule. It rejects manual cycles when an enabled beneficiary payout rule exists. The wallet allocation and cycle record share one database transaction; retries return the original cycle, and reusing a key with a different amount returns HTTP 409. A pessimistic schedule-row lock serialises concurrent cycle executions for the same user.

## Verified deposit integration

After the existing Flutterwave verification, deposit posting and wallet ledger transaction succeeds, the backend records a `VERIFIED_DEPOSIT` cycle when the user has an active salary schedule. The record links the verified deposit and allocation run and captures amount, allocated amount, remainder and resulting status. The next expected payday advances based on the Lagos business date and configured frequency.

Simulated deposits are never recorded as completed salary cycles.

## Financial safety

- The calendar schedule is planning metadata. It does not credit a wallet, initiate a payment, or run a split on a date.
- A manual cycle only uses already credited Available funds.
- Manual cycles execute savings allocations only; beneficiary payouts still require a verified deposit and approved KYC.
- Integer kobo is used throughout.
- Cycle idempotency prevents a retry from allocating the same funds twice.
- No production deployment or provider sandbox round-trip is implied.
