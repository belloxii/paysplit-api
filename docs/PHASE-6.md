# Phase 6 — Payment operations and reconciliation

## Scope

Phase 6 adds a restricted payment operations view to the existing administrator API. It is designed for operational investigation and reconciliation; it is not a second payment processor.

### Backend capabilities

- Paginated listing of Flutterwave payment intents, with an optional status filter.
- Reconciliation summary counters for payment intents and verified Flutterwave deposits.
- Local matching by the immutable Flutterwave transaction reference (tx_ref).
- Detection of successful intents without a corresponding deposit, deposits without a successful intent, and amount/currency/status mismatches.
- An explicit administrator reconciliation action that re-queries Flutterwave's transaction-verification endpoint using the provider transaction ID already stored against the intent.
- Every successful admin reconciliation action is recorded in the existing append-only audit-event stream.
- Hosted checkout URLs are excluded from administrator records.

### Security and financial invariants

- All routes are under /api/v1/admin/** and require the persisted ADMIN role through Spring Security.
- An administrator cannot supply an arbitrary provider transaction ID. The action uses only the ID already associated with the payment intent by a verified user request or signed Flutterwave webhook.
- The server verifies provider reference, currency and exact amount before a payment can be treated as successful.
- The server records the deposit through the existing idempotent DepositService; repeating reconciliation cannot create a second deposit, wallet posting, salary cycle or notification.
- The provider transaction ID is retained for subsequent investigations, including when the provider reports a pending or failed status.
- No admin endpoint can create a checkout, fabricate a successful payment, edit balances, retry a payout, issue a refund or move funds.
- Flutterwave credentials remain server-side. Use Flutterwave test credentials in the sandbox environment.

## API

| Method | Endpoint | Purpose |
|---|---|---|
| GET | /api/v1/admin/payments?page=0&size=20&status=SUCCESSFUL | Paginated payment intent operations list |
| GET | /api/v1/admin/payments/reconciliation | Reconciliation counters |
| POST | /api/v1/admin/payments/{intentId}/reconcile | Re-verify an intent against Flutterwave using its stored provider transaction ID |

The status query parameter is optional. Page size is constrained to 1–100.

### Reconciliation classifications

- MATCHED: successful intent and successful deposit agree on reference, amount and currency.
- MISSING_DEPOSIT: intent is marked successful but no corresponding Flutterwave deposit exists.
- DEPOSIT_WITHOUT_SUCCESSFUL_INTENT: a deposit exists while its payment intent is not successful.
- AMOUNT_OR_STATUS_MISMATCH: a deposit exists but does not agree with the payment intent.
- AWAITING_PROVIDER_CONFIRMATION: no verified deposit exists yet.

## Operational notes

A reconciliation request contacts Flutterwave and can fail with a gateway or provider error. Such a failure is not converted into a successful local payment. The operator should inspect the provider transaction and retry only after the provider is reachable. Reconciliation is intentionally limited to an existing intent with a previously stored provider transaction ID.

This phase does not query Flutterwave's account-wide transaction feed. It reconciles PaySplit's known payment intents against provider verification records. Account-wide settlement and fee reconciliation should be a separate later capability with provider statement ingestion and settlement references.
