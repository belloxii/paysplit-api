# PaySplit API

[![Backend CI](https://github.com/belloxii/paysplit-api/actions/workflows/ci.yml/badge.svg)](https://github.com/belloxii/paysplit-api/actions/workflows/ci.yml)

Spring Boot backend for PaySplit, an income-allocation application.

## Stack

- Java 21
- Spring Boot 3.5.7
- Maven
- Spring Web and Bean Validation
- Spring Security
- Spring Data JPA / Hibernate
- PostgreSQL
- Flyway
- JUnit 5

## Requirements

- JDK 21
- Maven 3.9+
- Docker with Docker Compose (for local PostgreSQL)

## Run locally

1. Start PostgreSQL:

   ```bash
   docker compose up -d postgres
   ```

2. Run the API:

   ```bash
   mvn spring-boot:run
   ```


3. Run backend tests (PostgreSQL must be running):

   ```bash
   mvn -B verify
   ```

4. Check health:

   ```bash
   curl http://localhost:8080/api/v1/health
   ```

The API reads database settings from environment variables. Defaults are provided for local Docker Compose only; replace them with secure values in deployed environments.

## Environment variables

| Variable | Local default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/paysplit` | PostgreSQL JDBC URL |
| `DB_USERNAME` | `paysplit` | Database username |
| `DB_PASSWORD` | `paysplit_local_only` | Local database password |
| `PORT` / `SERVER_PORT` | Render-provided `PORT`, otherwise `8080` | HTTP port |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000` | Allowed frontend origin |
| `JWT_SECRET` | local-only development key | Base64-encoded signing key; set a unique secret in deployment |
| `JWT_EXPIRATION_MS` | `3600000` | Access-token lifetime in milliseconds |

Flutterwave Standard Checkout is implemented on the feature branch. Configure `FLW_SECRET_KEY`, `FLW_WEBHOOK_HASH`, and `FLW_REDIRECT_URL` as backend-only environment variables. Never expose them through `NEXT_PUBLIC_*` or commit real credentials.

For local sandbox testing, copy `.env.example` to your local environment and set the Flutterwave Test Mode secret key and webhook hash. Set `FLW_REDIRECT_URL=http://localhost:3000/payments/return`. The webhook must be configured in the Flutterwave dashboard to point to the publicly reachable API endpoint `https://YOUR_API_HOST/api/v1/payments/webhook`; localhost cannot receive provider webhooks. Use a secure tunnel only for temporary local testing.

The frontend creates a checkout through the authenticated API and redirects to Flutterwave-hosted checkout. On return, the frontend sends the provider transaction ID and reference to the backend. The backend verifies the transaction directly with Flutterwave and checks the transaction ID, unique reference, exact expected NGN amount, and successful status before creating a PaySplit deposit and allocation entries. The webhook validates the `verif-hash` header and independently verifies the transaction. Pending/failed/cancelled transactions do not create deposits. Database uniqueness and row locking protect against duplicate callbacks.

API endpoints:
- `POST /api/v1/payments/checkout` (Bearer token; body `{ "amountMinor": 5000000 }`) returns `txRef` and `checkoutUrl`.
- `POST /api/v1/payments/verify?tx_ref=...&transaction_id=...` (Bearer token; confirms only the authenticated user's payment).
- `POST /api/v1/payments/webhook` (public provider endpoint; requires valid `verif-hash` header).

Checkout is an incoming payment to the merchant's Flutterwave account. It does not split an existing salary between bank accounts or execute downstream payouts. The existing demo-deposit endpoint remains explicitly simulated.

Never commit production credentials or real provider secrets. Generate a unique deployment signing key with `openssl rand -base64 48`; do not use the local development default.

## API

| Method | Endpoint | Purpose | Access |
|---|---|---|---|
| GET | `/api/v1/health` | Liveness check | Public |
| POST | `/api/v1/auth/register` | Create an account and issue an access token | Public |
| POST | `/api/v1/auth/login` | Authenticate and issue an access token | Public |
| GET | `/api/v1/rules` | List the authenticated user's allocation rules | Bearer token |
| POST | `/api/v1/rules` | Create an allocation rule | Bearer token |
| PUT | `/api/v1/rules/{id}` | Update an owned allocation rule | Bearer token |
| DELETE | `/api/v1/rules/{id}` | Delete an owned allocation rule | Bearer token |
| POST | `/api/v1/allocations/preview` | Preview the authenticated user's allocation plan | Bearer token |
| GET | `/api/v1/deposits` | List the authenticated user's simulated deposits and allocations | Bearer token |
| POST | `/api/v1/deposits/simulate` | Record a simulated deposit and its allocation entries; requires `Idempotency-Key` | Bearer token |
| POST | `/api/v1/payments/checkout` | Create a Flutterwave Standard Checkout session | Bearer token |
| POST | `/api/v1/payments/verify` | Verify a provider transaction and record a confirmed deposit | Bearer token |
| POST | `/api/v1/payments/webhook` | Receive and verify Flutterwave payment notifications | Flutterwave webhook hash |

All private business endpoints are protected by bearer-token authentication and per-user authorisation.

## Financial safety

- Monetary values are stored as integer minor units (kobo for NGN).
- Allocation records must be written atomically.
- Deposit processing must be idempotent.
- Reusing an idempotency key with a different payload must be rejected.
- User ownership must be checked server-side for every private resource.
- Simulated allocation is never described as a completed bank transfer.

The initial release does not intercept salary payments or hold customer funds. Any future live transfer feature requires supported provider capabilities, appropriate authorisation and compliance checks, verified webhooks, reconciliation, and production credentials.

The CI workflow runs the full Spring Boot test suite against PostgreSQL 16, applies all Flyway migrations, validates the JPA schema, exercises account/rule/preview/deposit workflows, and builds the API Docker image.

## Frontend and project overview

- Frontend and project entry point: https://github.com/belloxii/paysplit
- Architecture and required tool-choice writeup: https://github.com/belloxii/paysplit/tree/main/docs
