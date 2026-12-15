# PaySplit API

[![Backend CI](https://github.com/belloxii/paysplit-api/actions/workflows/ci.yml/badge.svg)](https://github.com/belloxii/paysplit-api/actions/workflows/ci.yml)

Java/Spring Boot API for PaySplit's income allocation, identity verification, collections, wallets, beneficiaries and payout workflows.

## Deployment status

- **Live frontend:** https://paysplit-finance.vercel.app/
- **Backend host:** AWS EC2 (Ubuntu), public IP `13.61.215.62`; the executable Spring Boot JAR is managed by the `paysplit` systemd service and listens internally on port 8080.
- **Intended API base URL:** `https://13.61.215.62/api/v1` (verify public HTTPS certificate and CORS before treating it as operational).
- **Database:** Neon PostgreSQL. On 15 December 2026 the service connected successfully; Flyway validated 41 migrations and reported schema version 41 up to date.
- **Health:** `curl -i http://localhost:8080/actuator/health` returned HTTP 200 with status `UP`.
- **Browser integration:** The Vercel frontend is deployed and is intended to call `https://13.61.215.62/api/v1`; the Vercel-to-API CORS/preflight path has previously failed and must be re-tested before calling the full deployment operational.

Use HTTPS for browser traffic from the HTTPS Vercel frontend. Confirm the configured API origin and exact backend CORS allowlist; a successful localhost health check does not establish public browser connectivity.

## Stack

- Java 21, Spring Boot 3.5.7 and Maven
- Spring Web, Validation, Security and Data JPA
- PostgreSQL (deployed Neon database reports PostgreSQL 18.7) and Flyway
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
curl http://localhost:8080/actuator/health
```

## Environment variables

| Variable | Purpose |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL connection |
| `PORT` / `SERVER_PORT` | HTTP port |
| `CORS_ALLOWED_ORIGINS` | Exact allowed browser origin(s); include `https://paysplit-finance.vercel.app` for the deployed frontend |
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

Start with the full [API reference](docs/API.md). It documents the endpoint catalogue, authentication, request examples, pagination, idempotency, webhooks, admin routes, errors, configuration and financial safety rules. The running application also exposes [Swagger UI](/swagger-ui.html), [OpenAPI JSON](/api-docs) and [OpenAPI YAML](/api-docs.yaml) on its host; these interactive/schema URLs are relative to the backend origin and are available after the API is running locally or on a verified deployment.

All private routes require a bearer token returned by login. New registrations receive a six-digit email verification code and an alternative one-time magic link. Either method verifies the address; neither issues a session until verification succeeds. All user-owned resources are scoped to the authenticated user.

The route list below is a high-level index; consult the API documentation and controller contracts for request/response details.

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/api/v1/health` | Application health check |
| GET | `/actuator/health` | Spring Boot health/readiness endpoint |
| GET | `/api/v1/profile/export` | Download the authenticated user's personal data export |
| POST | `/api/v1/auth/register` | Register and send email verification; no session until verified |
| POST | `/api/v1/auth/login` | Authenticate a verified email address and issue an access token |
| POST | `/api/v1/auth/email-verification/request` | Send or resend an email verification link/code |
| POST | `/api/v1/auth/email-verification/confirm` | Verify an email using its one-time magic-link token |
| POST | `/api/v1/auth/email-verification/confirm-otp` | Verify an email using its six-digit one-time code |
| GET/POST/PUT/DELETE | `/api/v1/rules` and `/api/v1/rules/{id}` | Manage allocation rules |
| POST | `/api/v1/allocations/preview` | Preview a split |
| GET | `/api/v1/deposits` | List deposit records and allocation results |
| POST | `/api/v1/deposits/simulate` | Record a labelled simulation; does not credit wallets |
| POST | `/api/v1/payments/flutterwave/checkout` | Create hosted NGN checkout |
| GET | `/api/v1/payments/flutterwave/verify` | Verify checkout directly with Flutterwave |
| POST | `/api/v1/virtual-accounts` | Create a temporary dynamic NGN collection account |
| POST | `/api/v1/virtual-accounts/permanent` | Provision a reusable static NGN salary collection account after approved KYC and explicit consent |
| POST | `/api/v1/kyc/sessions` | Start or resume Dojah EasyOnboard |
| GET | `/api/v1/beneficiaries/banks` | Retrieve Nigerian bank directory |
| POST | `/api/v1/beneficiaries/resolve` | Resolve bank account name |
| GET/POST | `/api/v1/beneficiaries` | List or create beneficiaries |
| GET | `/api/v1/wallets` | List wallet balances |
| GET | `/api/v1/wallets/statement` | Download a date-bounded CSV wallet statement |
| GET | `/api/v1/wallets/statement.pdf` | Download a date-bounded PDF wallet statement |
| GET/POST | `/api/v1/salary-schedule` | Read or update salary schedule |
| GET | `/api/v1/salary-cycles` | List salary-cycle execution history |
| POST | `/api/v1/salary-cycles/run-now` | Execute an idempotent manual salary-cycle allocation |
| GET/POST | `/api/v1/transfers` | List or initiate wallet-backed bank transfers |
| POST | `/api/v1/webhooks/flutterwave` | Signed Flutterwave collection/transfer webhook |
| POST | `/api/v1/webhooks/dojah/kyc` | Signed Dojah KYC webhook |

## Financial and security behaviour

- Money is stored as integer kobo. Allocation percentages are stored as basis points.
- A verified Flutterwave collection is checked server-to-server and recorded idempotently.
- Verified collections credit the Available wallet; allocation amounts move to separate Savings buckets through double-sided ledger entries.
- Simulated deposits never credit wallets. Automatic allocations run when a verified deposit is posted; users can also execute permitted manual allocations from Available funds.
- Beneficiaries require approved KYC before payout. Account numbers are encrypted at rest with AES-256-GCM and masked in API responses.
- Transfers require approved KYC and sufficient wallet funds. Funds are reserved before the provider call. Ambiguous responses remain reserved for reconciliation; verified failed transfers are refunded idempotently.
- In-app notifications are generated for key account, KYC and payout events. SMTP email delivery requires valid relay settings. SMS delivery is not connected.
- KYC widget callbacks are not authoritative. The backend validates the signed raw-body webhook and checks the completed result and verification-step statuses.
- Raw KYC webhook payloads are not persisted.

## Important sandbox and deployment limitations

Provider integration code is present. Account-specific Flutterwave and Dojah credentials, published Dojah widget configuration, webhook subscriptions and end-to-end sandbox verification remain acceptance dependencies. Dynamic virtual accounts are temporary; a reusable static NGN salary account is available after approved KYC and explicit consent, subject to merchant capability.

The backend process and database are healthy on EC2, but the live Vercel browser-to-API CORS path has previously failed and remains a deployment acceptance item. Do not enable live funds until provider sandbox tests, duplicate/retry tests, webhook reconciliation, transfer reversal handling, security review and operational controls are complete.

The frontend repository's admin workspace includes role-restricted user inspection, KYC review and sandbox salary pay-in tools. Self-service account deletion is not yet documented as implemented; users currently have a personal-data export capability.

## Related repository

Frontend and project documentation: https://github.com/belloxii/paysplit


## Database connection-pool tuning

The API uses HikariCP with conservative defaults suitable for the current single-instance deployment and a pooled PostgreSQL endpoint. The defaults are configurable per environment:

- `DB_POOL_MAX_SIZE` (default `10`)
- `DB_POOL_MIN_IDLE` (default `2`)
- `DB_POOL_CONNECTION_TIMEOUT_MS` (default `10000`)
- `DB_POOL_IDLE_TIMEOUT_MS` (default `300000`)
- `DB_POOL_MAX_LIFETIME_MS` (default `1500000`)
- `DB_POOL_KEEPALIVE_MS` (default `240000`)

Tune these against the database provider's connection limit and observed request concurrency. Do not increase the pool size without checking the database's available connection budget.
