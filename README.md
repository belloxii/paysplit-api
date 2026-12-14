# PaySplit API

[![Backend CI](https://github.com/belloxii/paysplit-api/actions/workflows/ci.yml/badge.svg)](https://github.com/belloxii/paysplit-api/actions/workflows/ci.yml)

Java/Spring Boot API for PaySplit's income allocation, identity verification, collections, wallets, beneficiaries and payout workflows.

## Stack

- Java 21, Spring Boot 3.5.7 and Maven
- Spring Web, Validation, Security and Data JPA
- PostgreSQL 16 and Flyway
- Flutterwave v3 for NGN collections and payouts
- Dojah EasyOnboard for hosted identity verification
- JUnit 5 and PostgreSQL-backed integration tests

## Requirements and local run

- JDK 21
- Maven 3.9+
- Docker with Docker Compose

```bash
docker compose up -d postgres
cp .env.example .env
mvn spring-boot:run
```

Run verification:

```bash
mvn -B verify
```

Health check:

```bash
curl http://localhost:8080/api/v1/health
```

## Environment variables

| Variable | Purpose |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL connection |
| `PORT` / `SERVER_PORT` | HTTP port |
| `CORS_ALLOWED_ORIGINS` | Exact frontend origin |
| `JWT_SECRET` | Unique base64-encoded signing key |
| `JWT_EXPIRATION_MS` | Default access-token lifetime |
| `JWT_REMEMBER_ME_EXPIRATION_MS` | Remembered sign-in token lifetime; defaults to 30 days |
| `FLW_BASE_URL` | Flutterwave v3 API base URL |
| `FLW_SECRET_KEY` | Server-side Flutterwave secret key |
| `FLW_WEBHOOK_SECRET_HASH` | Flutterwave `verif-hash` shared secret |
| `FLW_REDIRECT_URL` | Frontend checkout return URL |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` | SMTP relay host, port and credentials |
| `MAIL_FROM`, `MAIL_FROM_NAME` | Verified sender address and display name |
| `MAIL_SMTP_AUTH`, `MAIL_SMTP_STARTTLS`, `MAIL_SMTP_SSL_ENABLE` | SMTP authentication and TLS mode |
| `DOJAH_WIDGET_ID` | Published Dojah EasyOnboard widget ID |
| `DOJAH_APP_ID` | Dojah public App ID |
| `DOJAH_PUBLIC_KEY` | Dojah public widget key |
| `DOJAH_WEBHOOK_SECRET` | Per-subscription Dojah webhook HMAC secret |
| `BENEFICIARY_DATA_ENCRYPTION_KEY` | Base64-encoded 32-byte AES-256-GCM key |
| `BENEFICIARY_DATA_HASH_KEY` | Separate base64-encoded 32-byte HMAC key |
| `APP_SALARY_REMINDER_INTERVAL_MS` | Payday reminder poll interval; defaults to one hour |
| `APP_SALARY_REMINDER_INITIAL_DELAY_MS` | Initial reminder poll delay; defaults to 30 seconds |

See [Provider integrations](docs/PROVIDER-INTEGRATIONS.md) for dashboard setup, webhook URLs and key generation. Keep all provider secrets and data-protection keys in backend deployment secrets. Never commit them or expose them as `NEXT_PUBLIC_*`.

## API

See [API documentation](docs/API.md) for the generated OpenAPI/Swagger UI, health endpoints, rate limits and personal-data export.

All private routes require a bearer token returned by login. New registrations receive a six-digit email verification code and an alternative one-time magic link. Either method verifies the address; neither issues a session until verification succeeds. All user-owned resources are scoped to the authenticated user.

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/api/v1/health` | Health check |
| GET | `/api/v1/profile/export` | Download the authenticated user's personal data export |
| POST | `/api/v1/auth/register` | Register and send an email verification link; no session is issued until verification |
| POST | `/api/v1/auth/login` | Authenticate a verified email address and issue an access token |
| POST | `/api/v1/auth/email-verification/request` | Send or resend an email verification link |
| POST | `/api/v1/auth/email-verification/confirm` | Verify an email using its one-time magic-link token (24-hour expiry) |\n| POST | `/api/v1/auth/email-verification/confirm-otp` | Verify an email using its six-digit one-time code (10-minute expiry) |
| GET/POST/PUT/DELETE | `/api/v1/rules` and `/api/v1/rules/{id}` | Manage allocation rules |
| POST | `/api/v1/allocations/preview` | Preview a split |
| GET | `/api/v1/deposits` | List deposit records and allocation results |
| GET | `/api/v1/deposits/page` | Paginated deposits with optional date range |
| GET | `/api/v1/deposits/{id}` | Retrieve an owned deposit receipt |
| POST | `/api/v1/deposits/simulate` | Record a clearly labelled simulation; requires `Idempotency-Key` |
| POST | `/api/v1/payments/flutterwave/checkout` | Create hosted NGN checkout; requires `Idempotency-Key` |
| GET | `/api/v1/payments/flutterwave/verify` | Verify checkout directly with Flutterwave |
| POST | `/api/v1/virtual-accounts` | Create a temporary dynamic NGN collection account |
| POST | `/api/v1/virtual-accounts/permanent` | Provision one reusable static NGN salary collection account after approved KYC and explicit BVN/NIN consent |
| GET | `/api/v1/virtual-accounts` | List the user's collection accounts |
| POST | `/api/v1/kyc/sessions` | Start or resume Dojah EasyOnboard |
| GET | `/api/v1/admin/salary-deposits` | List recent confirmed customer salary collections for the admin dashboard |
| GET | `/api/v1/admin/users?status=VERIFIED` | Filter the administrator employee directory by verification status |
| GET | `/api/v1/admin/kyc/reviews` | List KYC sessions awaiting administrator review |
| POST | `/api/v1/admin/kyc/reviews/{sessionId}/decision` | Record an audited manual KYC decision |
| POST | `/api/v1/admin/salary-payins` | Create an administrator-initiated Flutterwave test checkout for an eligible user |
| GET | `/api/v1/admin/salary-payins` | Inspect administrator salary test runs and split results |
| GET | `/api/v1/admin/salary-payins/verify` | Verify the administrator checkout return with Flutterwave |
| GET | `/api/v1/kyc/sessions/current` | Get the latest KYC decision |
| GET | `/api/v1/beneficiaries/banks` | Retrieve Nigerian bank directory |
| POST | `/api/v1/beneficiaries/resolve` | Resolve bank account name |
| GET/POST | `/api/v1/beneficiaries` | List or create KYC-approved beneficiaries; create accepts an optional `category` (FAMILY, BILLS, SAVINGS, EDUCATION, HEALTH, BUSINESS or OTHER) |
| GET | `/api/v1/wallets` | List Available and Savings wallet balances |
| GET | `/api/v1/wallets/statement` | Download a date-bounded CSV wallet statement |
| GET | `/api/v1/wallets/statement.pdf` | Download a date-bounded PDF wallet statement |
| GET | `/api/v1/savings-wallets` | List the authenticated user's named savings wallets |
| POST | `/api/v1/savings-wallets` | Create a named savings wallet |
| PUT | `/api/v1/savings-wallets/{id}` | Update an owned savings wallet |
| DELETE | `/api/v1/savings-wallets/{id}` | Archive an eligible savings wallet without deleting ledger history |
| GET | `/api/v1/salary-schedule` | Retrieve the user's salary schedule |
| PUT | `/api/v1/salary-schedule` | Create or update the salary schedule |
| GET | `/api/v1/salary-cycles` | List salary-cycle execution history |
| POST | `/api/v1/salary-cycles/run-now` | Execute an idempotent manual savings allocation |
| GET/POST | `/api/v1/transfers` | List or initiate wallet-backed bank transfers |
| GET | `/api/v1/transfers/page` | Paginated transfers with optional date range |
| POST | `/api/v1/webhooks/flutterwave` | Signed Flutterwave collection/transfer webhook |
| POST | `/api/v1/webhooks/dojah/kyc` | Signed Dojah KYC webhook |

## Financial and security behaviour

- Money is stored as integer kobo. Allocation percentages are stored as basis points.
- A verified Flutterwave collection is checked server-to-server and recorded idempotently.
- Verified collections credit the Available wallet; allocation amounts move to separate Savings buckets through double-sided ledger entries.
- Simulated deposits never credit wallets. Automatic allocations run when a verified deposit is posted; users can also execute a manual split from Available funds.
- Beneficiaries can only be created after an APPROVED Dojah session. Account numbers are encrypted at rest with AES-256-GCM and are masked in API responses.
- Transfers require approved KYC and sufficient wallet funds. Funds are reserved before the provider call. Flutterwave transfer webhooks are verified server-to-server; failed transfers are refunded idempotently. Ambiguous responses remain reserved for reconciliation.
- In-app notifications are generated for verified deposits, KYC decisions and payout transfer outcomes. SMTP email delivery is supported for account-action emails and opted-in email notifications; SMTP credentials must be configured. SMS delivery is not connected.
- KYC widget callbacks are not authoritative. The backend validates the signed raw-body webhook and checks the completed result and verification-step statuses.
- Raw KYC webhook payloads are not persisted.

## Important sandbox limitations

The provider integration code is present, but successful sandbox round trips still require account-specific Flutterwave and Dojah credentials, a published Dojah widget, configured webhook subscriptions, and SMTP relay credentials. Dynamic virtual accounts remain temporary (one-hour default); a separate permanent static NGN account is available for salary collection after approved KYC and explicit consent. Confirm that static NGN accounts are enabled for the Flutterwave merchant before relying on the feature. No production provider keys are included in this repository.

Do not enable live funds until provider sandbox tests, duplicate/retry tests, webhook reconciliation, transfer reversal handling, security review, compliance checks and deployment controls are complete.

## Related repositories

- Frontend and project docs: https://github.com/belloxii/paysplit
- Original Figma frontend: https://github.com/belloxii/paysplit-figma

## Destination-aware salary allocation

Allocation rules can target an internal savings wallet or a saved bank beneficiary. Rules are evaluated in ascending priority; rules with equal priority retain their creation order. Percentages are calculated from gross verified income. If a rule cannot be funded from the remaining salary amount, it is recorded as skipped and later rules continue.

Beneficiary payout entries are created only from server-verified Flutterwave deposits. Their amounts are moved from spendable Available funds into a separate Pending payouts wallet. This ring-fences the money so manual transfers cannot spend it while KYC or provider processing is pending. Payout dispatch is idempotent per allocation entry, uses a persisted pending state, retries stale processing entries, and links the resulting transfer to the allocation run. KYC-blocked entries remain in Pending payouts and are retried after the user's latest KYC session becomes approved. Verified failed payouts are refunded to Available. Ambiguous provider outcomes remain reserved and require provider reconciliation; they are never automatically refunded.

The payout dispatcher runs every 15 seconds by default. Configure `APP_PAYOUT_DISPATCH_INTERVAL_MS` (Spring property `app.payout.dispatch-interval-ms`) to change the interval. Do not enable live transfers until Flutterwave sandbox callbacks, KYC webhooks, and reconciliation behaviour have been tested.

## Phase 2 — managed savings wallets

Savings wallets are user-owned destinations backed by the existing wallet account and ledger. Allocation rules must reference an active wallet ID; each wallet can have one rule. Archive is non-destructive and is blocked while a rule is linked or the balance is non-zero. See the frontend repository's [Phase 2 implementation notes](https://github.com/belloxii/paysplit/blob/phase-2/wallet-destinations/docs/PHASE-2.md).

## Phase 3 — salary schedules and cycles

See [Phase 3 API and safety notes](docs/PHASE-3.md). Salary schedules store expected pay frequency and the next payday. Dates are planning information only: a scheduled date never credits a wallet or automatically executes an allocation. Verified Flutterwave deposits are recorded as cycles when a schedule is active. An authenticated manual run can allocate existing Available funds using enabled savings and beneficiary rules, with idempotency protection. Beneficiary amounts are ring-fenced in Pending payouts and dispatched through the same approved-KYC, idempotent Flutterwave payout workflow used for verified-deposit allocations.

## Phase 4 — payday reminders and automation guardrails

See [Phase 4 implementation notes](docs/PHASE-4.md). The backend checks due active schedules and creates one in-app reminder per expected payday. Row-level database locks and a persisted reminder date prevent duplicate reminders across concurrent API instances. Reminders never create deposits or move money: the existing verified Flutterwave pay-in remains the event that triggers automatic allocation.


## Account profile and settings API

The account/settings endpoints are authenticated and scoped to the bearer-token principal:

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/api/v1/profile` | Read the current user's name, email, phone, country, currency, employer and email-verification flag |
| PUT | `/api/v1/profile` | Update editable profile and payroll-employer details |
| GET | `/api/v1/notification-preferences` | Read in-app, email and SMS preference flags |
| PUT | `/api/v1/notification-preferences` | Persist notification channel preferences |
| POST | `/api/v1/auth/change-password` | Change password after verifying the current password |

Password changes update the account's password-change timestamp. JWTs include a signed millisecond-precision issue-time claim; the authentication filter rejects tokens issued before the latest password change, revoking all existing sessions. Users must sign in again after changing their password.

Notification preferences are stored per user. SMTP email delivery is implemented through the configured relay for account verification, password reset and opted-in notification messages; actual delivery requires valid SMTP environment settings and provider acceptance. SMS delivery, MFA and individual device/session management are not currently implemented.

Allocation rules already support full updates through `PUT /api/v1/rules/{id}`; use the `enabled` field to pause or reactivate a rule. Salary schedule notes are persisted by `PUT /api/v1/salary-schedule`. Wallet statements support a caller-selected `from` and `to` date range (maximum 366 days) through `GET /api/v1/wallets/statement`.
