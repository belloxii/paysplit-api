# 7A — Financial-flow audit and double-entry ledger implementation specification

**Baseline:** `belloxii/paysplit-api` `main`, inspected 14 December 2026  
**Status:** Code audit completed for the current deposit, payment verification, transfer, allocation-payout dispatch, salary-cycle and wallet paths. A journal foundation and additive migration have been added on the 7A branch. The existing payment and wallet services are not yet switched to journal posting; this is deliberately an expand-only first step.

## Executive finding

PaySplit has a wallet balance table and an append-only-looking wallet activity table, and several internal wallet movements already emit paired debit/credit rows. It does **not yet have a complete double-entry accounting ledger**.

The current model stores the authoritative balance in `wallet_account.balance_minor`. Application services mutate that balance directly and separately insert `wallet_ledger_entry` rows. The activity rows do not identify a journal transaction or a counter-account, so the database cannot enforce that every financial event balances. A deposit is represented by a single wallet CREDIT row; a transfer reservation and refund are represented by single wallet rows. Internal allocations and payout holds have paired rows, but those pairs are not grouped or constrained as one balanced posting.

**Recommendation:** introduce a journal-based accounting core alongside the current wallet model, migrate balances with explicit opening-balance journals, dual-verify old and new balances, and only then switch reads/writes to journal-derived balances. Do not replace or zero existing balances in a single migration.

## 1. Current schema and code evidence

### Wallet account

File: `src/main/java/com/paysplit/api/wallet/WalletAccountEntity.java`

- Maps to `wallet_account`.
- Contains owner, display name, wallet type, NGN currency, `balance_minor`, optimistic-lock `version`, and timestamps.
- `credit()` and `debit()` mutate the stored balance directly.
- Debit rejects negative/insufficient amounts; credit uses `Math.addExact`.
- `balance_minor` is constrained non-negative in the initial migration.

### Wallet activity

Files:
- `src/main/java/com/paysplit/api/wallet/WalletLedgerEntryEntity.java`
- `src/main/java/com/paysplit/api/wallet/WalletLedgerEntryRepository.java`
- `src/main/resources/db/migration/V8__wallet_accounts_and_ledger.sql`

The `wallet_ledger_entry` row records user, wallet account, CREDIT/DEBIT, amount, currency, reference type/id, idempotency key, description and timestamp. A unique `(user_id, idempotency_key)` constraint provides a useful duplicate guard.

Missing accounting controls:
- no journal/header ID grouping the lines of one event;
- no general-ledger account/counter-account;
- no database rule requiring at least two lines per posted journal;
- no database or service invariant requiring total debits = total credits;
- no posting status / immutable posted-journal lifecycle;
- no reversal linkage or explicit correction model;
- no currency-aware balancing boundary.

### Posting paths inspected

File: `src/main/java/com/paysplit/api/wallet/WalletService.java`

| Flow | Current behaviour | Accounting gap |
|---|---|---|
| Verified collection | Credits Available balance and inserts one Available CREDIT row | No clearing/settlement counter-entry |
| Savings allocation | Debits Available, credits Savings and inserts two wallet rows | Paired rows are not one enforceably balanced journal |
| Beneficiary allocation hold | Debits Available, credits Pending payouts and inserts two wallet rows | Same; payout hold lifecycle needs journal linkage |
| Transfer reservation | Debits selected wallet and inserts one DEBIT row | No transfer-in-flight / payout-clearing counter-entry |
| Failed transfer refund | Credits source or Available and inserts one CREDIT row | No linked reversal journal; no enforcement against a second refund |
| Manual allocation | Mutates Available and destination balances and writes paired rows (beneficiary path also creates payout hold) | Same journal grouping and atomic posting gap |

The service methods are marked transactional, which is useful: a database transaction can make journal insertion and wallet projection updates atomic. However, transactionality alone does not make a posting balanced or protect all concurrent balance checks.

### API surface

File: `src/main/java/com/paysplit/api/wallet/WalletController.java`

- `GET /api/v1/wallets` returns wallet account responses.
- `POST /api/v1/wallets/allocations` executes a manual allocation with an Idempotency-Key.

The README also documents wallet CSV/PDF statements and deposit receipt retrieval. These reporting surfaces must continue to reconcile to the canonical posted journal after the migration.

## 2. Target accounting model

Introduce a general ledger with three core concepts:

1. **Ledger account** — stable accounting account, including system accounts and customer wallet sub-ledgers.
2. **Journal transaction** — one business event, with a unique business/idempotency reference, currency, effective/created timestamps, source reference and status.
3. **Journal entry** — one debit or credit line against a ledger account, with a positive amount in minor units.

A journal is postable only when it has at least two entries, all entries use the same currency, and the sum of debit amounts equals the sum of credit amounts. A posted journal is immutable. Corrections are new reversal/adjustment journals linked to the original; never edit or delete posted entries.

Recommended account classes:
- Assets: Flutterwave collection clearing, Flutterwave payout clearing / transfer-in-flight.
- Liabilities: customer Available wallets, Savings wallets, Pending payouts wallets.
- Revenue/expense accounts only when an actual fee, charge or recognised income flow is introduced. Do not invent fees.

Customer wallet balances are liabilities from PaySplit's perspective. Wallet display balances are the sum of posted journal activity for the corresponding wallet sub-ledger, or a rebuildable cached projection of that sum. The projection is not the accounting source of truth.

### Illustrative balanced postings

**Confirmed ₦100,000 collection**
- Debit: Flutterwave collection clearing — ₦100,000
- Credit: customer Available wallet liability — ₦100,000

**₦20,000 internal move from Available to Savings**
- Debit: customer Available wallet liability — ₦20,000
- Credit: customer Savings wallet liability — ₦20,000

**₦15,000 bank payout reservation**
- Debit: customer Available (or Pending payouts, for an allocation payout) liability — ₦15,000
- Credit: Flutterwave payout clearing / transfer-in-flight liability — ₦15,000

**Confirmed failed payout refund**
- Debit: Flutterwave payout clearing / transfer-in-flight — ₦15,000
- Credit: the correct customer wallet liability — ₦15,000

The exact treatment of provider settlement, fees, reversals and payout completion must follow actual Flutterwave reports and PaySplit's merchant settlement arrangement. Do not treat a checkout redirect or an ambiguous timeout as proof of settlement.

## 3. Migration strategy — preserve customer funds

Use an expand, reconcile, switch, contract rollout.

### Stage A — inventory and pre-migration reconciliation

Before any migration is applied:
- Take a restorable production database backup and record its restore test.
- Snapshot every wallet account ID, owner, type, currency and current `balance_minor`.
- Aggregate existing wallet ledger credits minus debits by wallet and compare with `balance_minor`.
- Identify accounts where the legacy ledger does not explain the stored balance. Do not silently plug or discard the difference.
- Reconcile confirmed deposits, allocations, payout holds, transfers and refunds against their business records and provider references.
- Produce an exception report; resolve or explicitly approve each opening-balance difference.

The existing activity table is not sufficient by itself to reconstruct all historical counterpart accounts. It must not be relabelled as a complete general ledger.

### Stage B — additive schema

Add new tables without dropping or changing the meaning of existing tables:
- `ledger_account`
- `journal_transaction`
- `journal_entry`

Add appropriate foreign keys, unique business/idempotency references, positive-amount checks, allowed-side checks, currency fields, timestamps, and indexes. Use a controlled posting service to enforce the balanced-journal invariant within a single database transaction. Where practical, add deferred database validation (for example, a deferred constraint trigger) so invalid/unbalanced journals cannot commit even if a code path bypasses the service.

Create one ledger account for each existing wallet account and the required system clearing accounts. Record each existing wallet's verified opening balance using a balanced opening journal against an approved migration opening-equity/legacy-conversion account. The opening journal is an explicit conversion bridge, not revenue. Its total must be reviewed and documented.

### Stage C — dual posting and parity

- Route each new financial event through one journal-posting service.
- During the transition, update the existing `wallet_account.balance_minor` projection in the same database transaction as the journal.
- Add a reconciliation job/query that recomputes each wallet balance from posted journals and compares it to the legacy projection.
- Alert/fail closed on parity mismatch; never auto-adjust customer balances.
- Ensure all external callbacks and retries resolve to the same journal transaction via stable idempotency keys.

### Stage D — journal-derived reads and cutover

- Switch wallet API, available-funds checks, statements, admin activity and payout dispatch to journal-derived balances or a rebuildable projection.
- Rebuild projections from the journal and verify exact parity against the pre-cutover snapshot.
- Keep legacy columns and rows during a monitored rollback window; stop writing them only after parity and rollback criteria are met.
- Remove the legacy balance as an authority only in a later, separately reviewed contract migration.

## 4. Required business-event mapping

| Business event | Required journal effect | Key/idempotency rule |
|---|---|---|
| Confirmed Flutterwave collection | Debit collection clearing; credit Available | One journal per verified provider transaction / deposit |
| Allocation to Savings | Debit Available; credit destination Savings | One journal per allocation entry |
| Allocation to beneficiary hold | Debit Available; credit Pending payouts | One journal per allocation entry |
| Dispatch payout from hold | Debit Pending payouts; credit payout clearing | One journal per transfer; do not spend hold twice |
| Manual bank transfer reservation | Debit Available; credit payout clearing | One journal per transfer |
| Successful payout | Clear payout clearing against provider settlement/appropriate settlement account | One completion posting per provider-confirmed transfer |
| Failed payout | Reverse the reservation to the original eligible wallet | One linked reversal; unique refund key |
| Reconciliation adjustment | Explicit approved adjustment journal | Requires reason, evidence and audit actor; never silent |
| Deposit reversal / chargeback | Explicit linked reversal or recovery journal | Provider event identity unique; handle already-spent funds as a debt/recovery case, not negative wallet balance |

A provider timeout or unknown status is **not** a failed payout. Keep the reservation in place until provider reconciliation establishes the outcome.

## 5. Invariants and tests required before cutover

1. Every POSTED journal has at least two entries.
2. Sum(DEBIT) = sum(CREDIT) for every posted journal, per currency.
3. Posted journal entries cannot be updated or deleted.
4. A duplicate business event / webhook cannot post a second journal.
5. A failed payout can be refunded once only; a later duplicate failure callback is a no-op.
6. A pending/ambiguous payout remains reserved and cannot be spent or refunded.
7. Concurrent spends cannot overdraw a wallet. Lock the wallet/sub-ledger row (or use a serializable/atomic conditional update) during available-funds validation and posting; optimistic versioning alone must be tested under contention.
8. Every journal and projection update commits or rolls back together.
9. Journal-derived balances equal the wallet projection after every posting and after a full rebuild.
10. Statement rows and totals reconcile to the same journal source.
11. Currency cannot be mixed inside a journal; all amounts remain integer minor units.
12. Manual and automatic allocation, salary-cycle retries and payout dispatch preserve existing idempotency and KYC rules.

Test both unit and PostgreSQL-backed integration cases, including concurrent duplicate webhooks, duplicate manual allocation keys, concurrent transfer reservations, payout success/failure/unknown outcomes, refund retries, allocation retries, and migration from a database containing non-zero balances and historical ledger entries.

## 6. Safe implementation sequence after this audit

1. Finish the flow inventory across deposit verification, webhook handlers, allocation orchestration, transfer lifecycle, payout dispatcher, salary-cycle scheduler, wallet statements, admin wallet views and all existing migrations/tests.
2. Add schema and domain model for journal accounts, transactions and entries; implement a single validated posting service.
3. Add opening-balance conversion and a read-only reconciliation report; test against a production-like database copy before deployment.
4. Convert verified deposits and internal allocations to balanced journal postings.
5. Convert transfer reservation, payout dispatch, success, failure and refund to linked balanced postings.
6. Add concurrency and duplicate-event integration tests; run parity checks under load.
7. Switch wallet reads and available-funds checks to the journal source/projection; monitor and retain rollback capability.
8. Only after 7A/7.1 is stable, proceed to the later roadmap work (7.2 reliability/reconciliation expansion, 7.3 receipts/email, 7.4 limits, 7.5 provider abstraction/error reporting, 7.6 accessibility/browser tests).

## 7. Explicit non-goals and safeguards

- This change does not alter Dojah verification, NIN/BVN capture, identity matching, AML checks, or approval policy.
- It does not change Flutterwave credentials, checkout configuration, virtual-account generation, payout destinations or provider selection.
- It does not invent transaction fees, wallet limits, or settlement assumptions.
- It does not backdate, delete, rewrite or silently reclassify historical wallet activity.
- It does not make a provider redirect or an HTTP 200 webhook response equivalent to verified financial settlement.
- It does not merge this work to `main`; implementation should be delivered through a reviewed pull request.

## 7A implementation added on the working branch

The branch now contains an additive journal foundation:

- `V10__double_entry_journal.sql` creates ledger accounts, journal transactions and journal entries.
- Existing wallet accounts are mapped to liability sub-accounts.
- Existing positive wallet balances are imported as explicit opening-balance journals against a currency-specific legacy conversion equity account. Existing `wallet_account.balance_minor` values and `wallet_ledger_entry` history are not modified.
- PostgreSQL deferred constraint triggers validate that every posted journal has at least two lines, equal debit and credit totals, and no currency mismatch.
- Database triggers prevent updates/deletes to posted journals and changes to entries belonging to posted journals.
- `JournalPostingService` validates balanced postings, validates account currency, fingerprints payloads for idempotency, and creates the header, entries and POSTED transition in one transaction.
- Unit tests cover unbalanced and one-line rejection, successful posting and idempotent replay.

### Remaining service integration boundary

This foundation is intentionally not yet authoritative for live balances. The existing services still update `wallet_account.balance_minor` and write `wallet_ledger_entry`; they do not yet call `JournalPostingService`. Do not enable a production cutover or treat the journal balances as complete until the event paths below are migrated and parity-tested.

## 8. Remaining integration map from the completed flow review

| Path | Existing safeguard / behaviour | Required journal integration |
|---|---|---|
| `FlutterwavePaymentService.verify` | Locks payment intent with `findByIdForUpdate`; checks provider reference, currency, amount and successful provider status before recording deposit; browser return and webhook converge on same verification path | Post collection clearing ↔ Available liability exactly once within the same transaction as deposit/allocation recording |
| Static virtual-account webhook | Re-verifies provider transaction and derives a unique deposit reference from Flutterwave transaction ID | Journal idempotency key must use the verified provider transaction identity; retain provider verification |
| `FlutterwaveWebhookController` | Validates webhook signature and delegates charge/transfer events to provider verification; webhook HTTP success is not itself proof of a successful payment | Keep signature + server-side verification; journal only after verified outcome |
| `FlutterwaveTransferService.createInternal` | Persists transfer, reserves wallet funds, sends provider request; duplicate/ambiguous provider responses remain pending review and are not refunded | Reservation journal must move customer liability to payout payable; do not release ambiguous reservations |
| `FlutterwaveTransferService.verifyWebhook` | Pessimistically locks transfer by reference; verifies provider ID/reference/currency/amount; terminal statuses short-circuit; failed outcomes refund | Success clears payout payable; verified failure reverses reservation once; keep the transfer lock and unique journal keys |
| `AllocationPayoutDispatcher` | Claims pending allocation entries, checks user/beneficiary and KYC state, retries transient failures | Move Pending payouts liability to payout payable at actual dispatch; do not double-reserve on retry |
| `SalaryCycleService.runNow` | Locks active salary schedule and uses cycle idempotency key; manual allocation has its own idempotency key | No separate journal for schedule bookkeeping; all monetary effects must come from the allocation journals |
| `DepositService` | Idempotently records verified deposits and allocation runs; calls `WalletService.postVerifiedDeposit` in the same transaction | Deposit and each allocation need stable, independently replay-safe journal identities |
| Wallet statements/admin views | Currently use legacy wallet activity and account balance projection | Read posted journals or a rebuildable projection after parity is proven |

### Migration and release gates

1. Run V10 against a disposable PostgreSQL database using the exact production schema/version and confirm Flyway succeeds.
2. Reconcile every existing wallet: legacy stored balance versus legacy activity-derived balance. Produce an exception report before approving any opening balance.
3. Verify opening journals equal the captured wallet balances and all journals balance by currency.
4. Implement and test live posting for deposits, internal allocations, payout holds, manual transfers, payout completion and refunds.
5. Add PostgreSQL integration tests for duplicate webhook/browser-return races, duplicate transfer failure callbacks, concurrent spending and journal immutability.
6. Run journal-versus-wallet parity reports over representative production data; resolve all exceptions before switching reads.
7. Keep legacy balances and activity during the rollback window. Do not drop or overwrite them in this phase.

The new foundation is a starting point for 7.1, not evidence that the double-entry ledger rollout is complete or safe to enable in production.
