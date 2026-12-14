# Phase 3 — salary schedules and cycles

PaySplit salary schedules store expected payday information and durable salary-cycle execution history. A schedule is planning metadata; it does not create funds or initiate a payment.

## Endpoints

All endpoints require a bearer token.

| Method | Endpoint | Behaviour |
|---|---|---|
| GET | `/api/v1/salary-schedule` | Returns the current schedule, or HTTP 204 if none exists |
| PUT | `/api/v1/salary-schedule` | Creates or updates the current user's schedule |
| GET | `/api/v1/salary-cycles` | Lists salary-cycle history |
| POST | `/api/v1/salary-cycles/run-now` | Executes a manual allocation against already-credited Available funds |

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

The endpoint requires an active schedule and sufficient Available balance. The allocation uses the enabled rules supported by the current salary-cycle service, including savings destinations and beneficiary payout rules. Beneficiary payout amounts are moved into the Pending payouts wallet and enter the shared KYC-gated, idempotent payout process; they are not treated as completed transfers until provider verification confirms the outcome.

The wallet allocation and cycle record are committed transactionally. Retries with the same idempotency key return the original cycle; reusing a key with a different amount returns HTTP 409. A pessimistic schedule-row lock serialises concurrent cycle executions for the same user.

## Verified deposit integration

After Flutterwave transaction verification, deposit posting and wallet-ledger posting succeed, the backend records a `VERIFIED_DEPOSIT` cycle when the user has an active salary schedule. The record links the verified deposit and allocation run and captures amount, allocated amount, remainder and resulting status. The next expected payday advances based on the Africa/Lagos local date and configured frequency.

Simulated deposits are never recorded as completed salary cycles.

## Financial safety

- The calendar schedule is planning metadata. It does not credit a wallet, initiate a payment, or run a split solely because a date has arrived.
- A manual cycle only uses already-credited Available funds.
- Beneficiary payouts remain subject to approved KYC, idempotency, provider verification and reconciliation.
- Integer kobo is used throughout.
- Cycle idempotency and row-level locking prevent a retry or concurrent request from allocating the same funds twice.
- No production provider round-trip is implied by the existence of this implementation; use sandbox credentials and verify the deployed webhook flow.
