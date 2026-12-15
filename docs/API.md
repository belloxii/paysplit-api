# PaySplit API Reference

This document is the human-readable API guide for the PaySplit Spring Boot backend. The generated OpenAPI document is the authoritative source for the complete Java response schemas and validation metadata; use Swagger UI to inspect and try operations against the running build.

- **API version:** v1
- **Base path:** `/api/v1`
- **OpenAPI version label:** 1.0
- **Backend stack:** Java 21 / Spring Boot 3.5.7
- **Content type:** JSON unless an operation specifies PDF, CSV, image, or an empty response
- **Currency:** NGN
- **Money representation:** integer minor units (kobo), not decimal naira

## 1. API hosts and interactive reference

### Local development

Start the backend, then open:

| Resource | URL |
|---|---|
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/api-docs |
| OpenAPI YAML | http://localhost:8080/api-docs.yaml |
| Application health | http://localhost:8080/api/v1/health |
| Actuator health | http://localhost:8080/actuator/health |
| Liveness | http://localhost:8080/actuator/health/liveness |
| Readiness | http://localhost:8080/actuator/health/readiness |

### Deployed environment

- Frontend: https://paysplit-finance.vercel.app/
- EC2 public IP: `13.61.215.62`
- Intended API base URL: `https://13.61.215.62/api/v1`

**Deployment caveat:** the EC2 IP and intended URL are recorded for deployment configuration, but public HTTPS certificate validity, reverse-proxy routing, browser CORS preflight, and the full Vercel-to-API journey must be verified before treating that URL as a confirmed production endpoint. A successful localhost health check does not prove public HTTPS works. Do not call an HTTPS frontend API over plain HTTP.

Set the frontend's `NEXT_PUBLIC_API_BASE_URL` to the verified HTTPS origin including `/api/v1`. Example only:

```env
NEXT_PUBLIC_API_BASE_URL=https://<verified-api-host>/api/v1
```

Configure the backend with the exact browser origin:

```env
CORS_ALLOWED_ORIGINS=https://paysplit-finance.vercel.app
```

Preserve any required local development origins using the delimiter format supported by the application configuration.

## 2. Authentication

### Bearer tokens

All routes require authentication unless explicitly marked **Public** or **Provider-signed** below. Authentication is stateless JWT.

Send the access token in every protected request:

```http
Authorization: Bearer <access-token>
Content-Type: application/json
```

In Swagger UI, select **Authorize** and paste the access token without the `Bearer ` prefix.

### Registration and verification sequence

1. Call `POST /auth/register` with name, email and password.
2. The API creates an unverified account and sends an email verification link and one-time code.
3. The user confirms either the magic-link token or the six-digit OTP.
4. Call `POST /auth/login` after verification to receive a JWT.
5. Use the returned token for protected routes.

Registration does not issue a session. Verification links are single-use and expire after 24 hours. OTP expiry and attempt rules are controlled by the backend verification service. The resend endpoint intentionally returns a generic accepted response to avoid revealing whether an email is registered.

### Token lifetime

- Default access-token lifetime: `JWT_EXPIRATION_MS` (default 3,600,000 ms / 1 hour).
- Remember-me lifetime: `JWT_REMEMBER_ME_EXPIRATION_MS` (default 2,592,000,000 ms / 30 days).
- Passwords are BCrypt encoded (cost 12).
- Password reset and email-verification tokens are one-time actions; do not log or share them.

### Authorization

- User routes operate on the authenticated account; the API does not accept a user ID to select another user's private resources.
- Every `/api/v1/admin/**` route requires the `ADMIN` role.
- Flutterwave and Dojah webhooks do not use user JWTs. They require provider-specific signature verification.

## 3. Common conventions

### Money

All `amountMinor` fields are integer kobo.

| Naira amount | API value |
|---:|---:|
| ₦1.00 | `100` |
| ₦100.00 | `10000` |
| ₦1,000.00 | `100000` |
| ₦10,000.00 | `1000000` |

Do not send floating-point amounts. For NGN, divide a displayed kobo value by 100 to render naira.

### Identifiers and dates

- Resource IDs are UUID strings unless the generated schema states otherwise.
- Timestamps are ISO-8601 instants, normally UTC (for example, `2026-12-15T12:30:00Z`).
- Date filters use ISO date format `YYYY-MM-DD`.
- Salary-cycle scheduling and dashboard month grouping use the `Africa/Lagos` business timezone.

### Idempotency

The following money-moving or payment-creation operations require an `Idempotency-Key` header:

- `POST /deposits/simulate`
- `POST /payments/flutterwave/checkout`
- `POST /virtual-accounts`
- `POST /virtual-accounts/permanent`
- `POST /salary-cycles/run-now`
- `POST /transfers`
- `POST /wallets/allocations`
- `POST /admin/salary-payins`

Use a new unpredictable key for each logical operation and reuse the same key when retrying that exact operation after a timeout. Do not generate a new key for a retry. The key is not a substitute for checking the operation's final status.

Example:

```http
Idempotency-Key: 2c3c5c44-6f43-4d31-b5d5-3e4f0b5a4f20
```

### Pagination

Paged endpoints generally accept zero-based `page` and `size` query parameters. Defaults vary by endpoint; see the route catalogue. The common page response type is used where indicated. Do not assume every list endpoint is paginated.

### Rate limits

Fixed-window, per-client-IP limits:

| Route group | Limit |
|---|---:|
| Authentication (`/api/v1/auth/**`) | 10 requests/minute |
| Transfers, payments, KYC, profile export, beneficiaries, virtual accounts, wallets and salary schedule | 30 requests/minute |
| Administrator operations | 60 requests/minute |

A limited response returns HTTP `429` and `Retry-After`, `X-RateLimit-Limit`, and `X-RateLimit-Remaining` headers. Provider webhooks, health probes and CORS preflight requests are exempt. The limiter is in-memory and per application instance; multi-instance production requires a shared rate-limit store and trusted-proxy configuration.

## 4. Endpoint catalogue

All paths below are relative to `/api/v1`, unless explicitly shown as actuator or documentation paths. **Auth** means a PaySplit JWT is required. **Admin** means JWT plus `ADMIN` role. **Public** means no user JWT. **Provider-signed** means provider signature verification is required.

### Health and API discovery

| Method | Path | Access | Description |
|---|---|---|---|
| GET | `/health` | Public | Application health payload |
| GET | `/actuator/health` | Public | Spring health/readiness aggregate |
| GET | `/actuator/health/liveness` | Public | Liveness probe |
| GET | `/actuator/health/readiness` | Public | Readiness probe |
| GET | `/api-docs` | Public | OpenAPI JSON |
| GET | `/api-docs.yaml` | Public | OpenAPI YAML |
| GET | `/swagger-ui.html` | Public | Swagger UI |

### Authentication and account actions

| Method | Path | Access | Description |
|---|---|---|---|
| POST | `/auth/register` | Public | Create an account and initiate email verification |
| POST | `/auth/login` | Public | Sign in a verified account and issue JWT |
| POST | `/auth/email-verification/request` | Public | Send/resend email verification |
| POST | `/auth/email-verification/confirm` | Public | Confirm verification using magic-link token |
| POST | `/auth/email-verification/confirm-otp` | Public | Confirm verification using six-digit OTP |
| POST | `/auth/password-reset/request` | Public | Request a password-reset email |
| POST | `/auth/password-reset/confirm` | Public | Set a new password using reset token |
| POST | `/auth/change-password` | Auth | Change the current user's password |

Request examples:

**Register**

```http
POST /api/v1/auth/register
Content-Type: application/json
```

```json
{
  "fullName": "Ada Example",
  "email": "ada@example.com",
  "password": "a-long-password-at-least-12-characters"
}
```

Constraints: `fullName` required, max 120 characters; valid email, max 320; password 12–72 characters. Returns HTTP 201 with a registration response. It does not return a JWT.

**Login**

```json
{
  "email": "ada@example.com",
  "password": "a-long-password-at-least-12-characters",
  "rememberMe": false
}
```

Returns the authentication response including the access token. Set `rememberMe` to true to request the longer configured token lifetime.

**Request verification / password reset**

```json
{ "email": "ada@example.com" }
```

Both request endpoints return HTTP 202 with no response body. The response is intentionally generic.

**Confirm magic link**

```json
{ "token": "<one-time-token-from-email>" }
```

**Confirm OTP**

```json
{ "code": "123456" }
```

Both confirmation routes return HTTP 204 on success.

**Confirm password reset**

```json
{
  "token": "<one-time-reset-token>",
  "newPassword": "a-new-password-at-least-12-characters"
}
```

**Change password**

```json
{
  "currentPassword": "current-password",
  "newPassword": "a-new-password-at-least-12-characters"
}
```

Password change returns HTTP 204 on success.

### Profile and personal data

| Method | Path | Access | Description |
|---|---|---|---|
| GET | `/profile` | Auth | Read current user's profile |
| PUT | `/profile` | Auth | Update profile |
| GET | `/profile/photo` | Auth | Read profile photo (JPEG) |
| POST | `/profile/photo` | Auth | Upload profile photo (multipart field `file`) |
| GET | `/profile/export` | Auth | Export current user's personal and financial account data |

**Update profile example**

```json
{
  "fullName": "Ada Example",
  "phone": "+2348012345678",
  "countryCode": "NG",
  "currency": "NGN",
  "employerName": "Example Ltd"
}
```

The profile update requires a name, two-letter uppercase country code and three-letter uppercase currency code. Phone and employer are optional.

Profile photo upload uses `multipart/form-data` with the file part named `file`. The configured upload limit is 5 MB per file; the request limit is 6 MB. The photo read endpoint responds with `image/jpeg`.

The data export includes the authenticated user's profile, KYC status and safe Dojah summary, salary schedule, notification preferences, salary collection account, wallets, beneficiaries, split rules, deposits and transfers. It is audited. It excludes password hashes, authentication tokens and raw identity-provider payloads. The export includes sensitive account details needed by the user; store it securely.

### Dashboard

| Method | Path | Access | Description |
|---|---|---|---|
| GET | `/dashboard/summary` | Auth | Aggregated dashboard data: profile, KYC, rules, recent deposits/transfers, wallets, salary schedule, totals and six-month cash flow |

The summary is scoped to the signed-in user. Incoming monthly totals are based on verified deposits; outgoing totals are based on successful transfers. Amounts are in minor units.

### KYC

| Method | Path | Access | Description |
|---|---|---|---|
| POST | `/kyc/sessions` | Auth | Start or resume a Dojah EasyOnboard verification session |
| GET | `/kyc/sessions/current` | Auth | Retrieve current user's KYC session/status |
| POST | `/webhooks/dojah/kyc` | Provider-signed | Receive Dojah KYC status updates |

**Start KYC**

```json
{
  "identityType": "NIN",
  "identityNumber": "12345678901",
  "consent": true
}
```

`identityType` is `NIN` or `BVN`; identity number must contain 11 digits; explicit consent must be true. The identity number is sensitive personal information. Send it only over HTTPS and never place it in client logs, analytics, URLs or support tickets.

Dojah webhook: configure the provider to POST the raw event body to `/api/v1/webhooks/dojah/kyc` with the `x-dojah-signature` header. The backend validates an HMAC-SHA256 signature over the raw request body using `DOJAH_WEBHOOK_SECRET`. Invalid signatures are rejected. Widget/browser callbacks alone are not authoritative.

### Beneficiaries

| Method | Path | Access | Description |
|---|---|---|---|
| GET | `/beneficiaries/banks` | Auth | Retrieve supported bank directory |
| POST | `/beneficiaries/resolve` | Auth | Resolve a bank account and return verified account details |
| POST | `/beneficiaries` | Auth | Save a resolved beneficiary |
| GET | `/beneficiaries` | Auth | List current user's beneficiaries |
| GET | `/beneficiaries/{beneficiaryId}` | Auth | Read beneficiary details |
| GET | `/beneficiaries/{beneficiaryId}/transfers` | Auth | Read beneficiary transfer history |
| PUT | `/beneficiaries/{beneficiaryId}` | Auth | Update beneficiary category/narration |
| DELETE | `/beneficiaries/{beneficiaryId}` | Auth | Archive beneficiary (204) |

**Resolve / create beneficiary**

```json
{
  "bankCode": "044",
  "accountNumber": "0123456789",
  "category": "BILLS",
  "narration": "Monthly household bills"
}
```

Account number must be exactly 10 digits. Category defaults to `OTHER`. Supported categories: `FAMILY`, `PERSONAL`, `RENT`, `UTILITIES`, `EDUCATION`, `BILLS`, `SAVINGS`, `HEALTH`, `BUSINESS`, `OTHER`. Narration is optional (max 180 characters).

Resolution is not the same as saving: call `/resolve` to validate the bank/account, then `POST /beneficiaries` to persist the beneficiary. Beneficiary endpoints return masked account data; account numbers are encrypted at rest. Duplicate provider beneficiary responses must not be treated as proof of a valid local record without verifying the provider identity.

Beneficiary transfer history accepts `page` (default 0) and `size` (default 10).

### Allocation rules and preview

| Method | Path | Access | Description |
|---|---|---|---|
| GET | `/rules` | Auth | List current user's allocation rules |
| POST | `/rules` | Auth | Create allocation rule (201) |
| PUT | `/rules/{id}` | Auth | Update allocation rule |
| DELETE | `/rules/{id}` | Auth | Delete allocation rule (204) |
| POST | `/allocations/preview` | Auth | Preview how a deposit would be distributed without moving funds |

**Create/update rule example**

```json
{
  "name": "Emergency savings",
  "type": "PERCENTAGE",
  "value": 2000,
  "priority": 1,
  "enabled": true,
  "destinationType": "WALLET",
  "destinationReference": "wallet-uuid-or-supported-reference"
}
```

The `type` must match an enum value in the generated OpenAPI schema. `value` must be positive; `priority` is 1–10; `destinationType` is `LABEL`, `WALLET` or `BENEFICIARY`. The exact accepted enum values and destination-reference semantics are exposed in the running OpenAPI schema.

**Preview**

```json
{ "depositAmountMinor": 250000 }
```

The preview is informational; it does not debit or credit a wallet.

### Salary schedule and cycles

| Method | Path | Access | Description |
|---|---|---|---|
| GET | `/salary-schedule` | Auth | Read salary schedule (204 if none exists) |
| PUT | `/salary-schedule` | Auth | Create/update salary schedule |
| GET | `/salary-cycles` | Auth | List salary-cycle history |
| POST | `/salary-cycles/run-now` | Auth + idempotency | Run an immediate salary allocation cycle (201) |

**Save schedule**

```json
{
  "frequency": "MONTHLY",
  "nextPayDate": "2027-01-25",
  "expectedAmountMinor": 50000000,
  "active": true,
  "notes": "Monthly payroll"
}
```

Frequency is `MONTHLY`, `BIWEEKLY` or `WEEKLY`. `nextPayDate` is required; expected amount, if supplied, must be positive. Notes are optional (max 240 characters).

**Run cycle**

```json
{ "amountMinor": 50000000 }
```

Include `Idempotency-Key`. The cycle uses the current user's configured allocation rules and the backend's financial eligibility checks.

### Deposits and collections

| Method | Path | Access | Description |
|---|---|---|---|
| GET | `/deposits` | Auth | List current user's deposits |
| GET | `/deposits/page` | Auth | Filtered/paginated deposits |
| GET | `/deposits/{id}` | Auth | Read one deposit |
| POST | `/deposits/simulate` | Auth + idempotency | Create a clearly labelled test/simulation record; does not credit wallet |

Deposit page query parameters: `from`, `to` (ISO dates), `query`, `status`, `page` (default 0), `size` (default 20).

**Simulate deposit**

```http
POST /api/v1/deposits/simulate
Idempotency-Key: <unique-key>
Content-Type: application/json
```

```json
{
  "amountMinor": 250000,
  "currency": "NGN"
}
```

Simulation records are not real provider-confirmed deposits and must never be treated as available wallet funds.

### Flutterwave checkout and virtual accounts

| Method | Path | Access | Description |
|---|---|---|---|
| POST | `/payments/flutterwave/checkout` | Auth + idempotency | Create hosted Flutterwave checkout (201) |
| GET | `/payments/flutterwave/verify` | Auth | Verify a checkout using `txRef` and `transactionId` |
| POST | `/virtual-accounts` | Auth + idempotency | Create temporary/dynamic collection virtual account (201) |
| POST | `/virtual-accounts/permanent` | Auth + idempotency | Create permanent salary collection account (201) |
| GET | `/virtual-accounts` | Auth | List current user's virtual accounts |
| POST | `/webhooks/flutterwave` | Provider-signed | Receive Flutterwave charge/transfer events |

**Create checkout**

```http
POST /api/v1/payments/flutterwave/checkout
Idempotency-Key: <unique-key>
Content-Type: application/json
```

```json
{ "amountMinor": 250000 }
```

The response contains a payment-intent ID, transaction reference, amount, currency, status, checkout URL and creation timestamp. Redirect the user to the returned checkout URL. Do not mark the payment as successful based only on the browser redirect; verify server-side.

**Verify checkout**

```http
GET /api/v1/payments/flutterwave/verify?txRef=<transaction-reference>&transactionId=<provider-id>
Authorization: Bearer <access-token>
```

Both query parameters are required. The backend verifies the transaction with Flutterwave and scopes the intent to the authenticated user.

**Create temporary virtual account**

```json
{ "amountMinor": 250000 }
```

Include `Idempotency-Key`. The account is created for the requested collection amount according to provider capability and response.

**Create permanent virtual account**

The current controller's permanent-account route accepts an empty JSON body and does not accept identity fields in this request. Provisioning is based on the user's approved KYC identity already held by the backend; the backend checks consent and provider eligibility as part of the service flow. Include `Idempotency-Key`.

Flutterwave webhook: configure the provider to POST to `/api/v1/webhooks/flutterwave`. The handler checks the `verif-hash` header against `FLW_WEBHOOK_SECRET_HASH`, then verifies supported `charge.completed` and `transfer.completed` events with the provider. Unrecognized event types are acknowledged without applying a financial state change. Webhook delivery must be treated as at-least-once; provider verification and idempotent posting protect against duplicate events.

### Wallets, savings and statements

| Method | Path | Access | Description |
|---|---|---|---|
| GET | `/wallets` | Auth | List wallet accounts and balances |
| POST | `/wallets/allocations` | Auth + idempotency | Execute a manual allocation from eligible available funds |
| GET | `/wallets/statement` | Auth | Download wallet statement as CSV |
| GET | `/wallets/statement.pdf` | Auth | Download wallet statement as PDF |
| GET | `/savings-wallets` | Auth | List savings wallets |
| POST | `/savings-wallets` | Auth | Create savings wallet (201) |
| PUT | `/savings-wallets/{id}` | Auth | Update savings wallet |
| DELETE | `/savings-wallets/{id}` | Auth | Archive savings wallet (204) |
| GET | `/savings-wallets/{id}/activity` | Auth | List savings wallet activity |

**Manual allocation**

```json
{ "amountMinor": 50000 }
```

Include `Idempotency-Key`. The service validates available funds and posts the corresponding ledger movements. It is not a bank transfer.

**Create savings wallet**

```json
{
  "name": "Emergency fund",
  "category": "EMERGENCY",
  "targetMinor": 10000000,
  "description": "Keep a reserve for unexpected expenses"
}
```

Category must be one of `GENERAL`, `EMERGENCY`, `RENT`, `EDUCATION`, `HEALTH`, `TRAVEL`, `FAMILY`, `OTHER`. Target is optional. Description is optional (max 240 characters).

**Download statement**

Both statement routes require `from` and `to` ISO date query parameters:

```http
GET /api/v1/wallets/statement?from=2026-12-01&to=2026-12-31
GET /api/v1/wallets/statement.pdf?from=2026-12-01&to=2026-12-31
```

The CSV route returns `text/csv`; the PDF route returns `application/pdf`. Both are attachment downloads. Use a date range appropriate to the user's statement request.

### Transfers

| Method | Path | Access | Description |
|---|---|---|---|
| POST | `/transfers` | Auth + idempotency | Initiate bank transfer from an eligible wallet (201) |
| GET | `/transfers` | Auth | List current user's transfers |
| GET | `/transfers/page` | Auth | Filtered/paginated transfer history |

Transfer page query parameters: `from`, `to` (ISO dates), `query`, `status`, `page` (default 0), `size` (default 20).

**Create transfer**

```http
POST /api/v1/transfers
Idempotency-Key: <unique-key>
Content-Type: application/json
```

```json
{
  "beneficiaryId": "11111111-1111-4111-8111-111111111111",
  "walletAccountId": "22222222-2222-4222-8222-222222222222",
  "amountMinor": 125000,
  "narration": "Monthly contribution"
}
```

The beneficiary and wallet must belong to the authenticated user. The backend enforces KYC and available-funds checks. A transfer response includes its internal ID, beneficiary/wallet IDs, amount/currency, reference, status, provider transfer ID (when available), narration and creation time.

Funds are reserved before the provider call. If provider outcome is ambiguous, the reservation remains pending reconciliation; a verified failed transfer is reversed/refunded idempotently. Do not assume a timeout means the transfer failed, and do not retry with a new idempotency key.

### Notifications

| Method | Path | Access | Description |
|---|---|---|---|
| GET | `/notifications` | Auth | List current user's notifications |
| POST | `/notifications/{id}/read` | Auth | Mark a notification as read |
| GET | `/notification-preferences` | Auth | Read notification preferences |
| PUT | `/notification-preferences` | Auth | Update notification preferences |

**Update preferences**

```json
{
  "inAppEnabled": true,
  "emailEnabled": true,
  "smsEnabled": false
}
```

SMS delivery is not currently connected; enabling the preference does not imply an SMS provider is active.

### Administrator operations

Every route below requires an authenticated `ADMIN` role. Ordinary user tokens receive HTTP 403.

| Method | Path | Description |
|---|---|---|
| GET | `/admin/access` | Verify current admin access |
| GET | `/admin/overview` | Platform overview and operational totals |
| GET | `/admin/users` | Search/paginate users (`query`, `status`, `page`, `size`; defaults: empty, optional, 0, 20) |
| GET | `/admin/users/{userId}` | Inspect user account and safe review metadata |
| GET | `/admin/users/{userId}/wallet-activity` | Search user's wallet activity (`query`, `entryType`, `page`, `size`; defaults: empty, optional, 0, 10) |
| GET | `/admin/kyc/reviews` | List pending KYC reviews (`page`, `size`; defaults 0, 20) |
| POST | `/admin/kyc/reviews/{sessionId}/decision` | Approve/reject a KYC review with reason |
| POST | `/admin/users/{userId}/kyc/revoke` | Revoke KYC approval with reason |
| GET | `/admin/salary-deposits` | Search/paginate salary deposits (`query`, `status`, `from`, `to`, `page`, `size`) |
| GET | `/admin/salary-deposits/{depositId}` | Inspect salary deposit details |
| POST | `/admin/salary-payins` | Initiate sandbox salary pay-in for a user |
| GET | `/admin/salary-payins` | List salary pay-ins (`page`, `size`; defaults 0, 20) |
| GET | `/admin/salary-payins/verify` | Verify salary pay-in by `txRef` and `transactionId` |
| GET | `/admin/payments` | Search/paginate payment intents (`status`, `query`, `from`, `to`, `page`, `size`) |
| GET | `/admin/payments/reconciliation` | Payment reconciliation overview |
| POST | `/admin/payments/{intentId}/reconcile` | Reconcile a payment intent with provider |

**KYC decision**

```json
{
  "decision": "APPROVE",
  "reason": "Identity checks and required verification steps passed."
}
```

Decision must be `APPROVE` or `REJECT`; reason is required (max 1,000 characters). The decision is audited with administrator, timestamp and reason.

**Revoke KYC approval**

```json
{ "reason": "Approval withdrawn following compliance review." }
```

**Initiate salary pay-in**

```json
{
  "userId": "11111111-1111-4111-8111-111111111111",
  "amountMinor": 5000000
}
```

Include `Idempotency-Key`; amount must be at least 100 minor units. This operation is an administrator-controlled sandbox salary pay-in, not a general customer payment endpoint.

**Admin salary deposits query example**

```http
GET /api/v1/admin/salary-deposits?query=ada&status=PAID&from=2026-12-01&to=2026-12-31&page=0&size=20
```

Admin KYC responses deliberately exclude BVN/NIN values, selfie media and signed provider document URLs. Use admin review data only for the stated operational purpose.

## 5. Standard HTTP status and error handling

The exact response schemas for each operation are available in OpenAPI. Common status meanings:

| Status | Meaning | Client action |
|---:|---|---|
| 200 | Request succeeded | Process response |
| 201 | Resource created | Store returned resource ID |
| 202 | Request accepted for asynchronous email action | Show neutral confirmation |
| 204 | Success with no response body | Do not attempt JSON parsing |
| 400 | Invalid request, validation failure or malformed provider event | Correct request; do not blindly retry |
| 401 | Missing/expired/invalid JWT or invalid webhook signature | Sign in again or inspect provider signature configuration |
| 403 | Authenticated but not permitted (including non-admin calling admin route) | Do not retry without authorization |
| 404 | Resource not found or not visible to this user | Check identifier and ownership |
| 409 | State conflict, duplicate/idempotency conflict or business-rule conflict where returned | Fetch current resource state |
| 429 | Rate limit exceeded | Respect `Retry-After` |
| 5xx | Server/provider integration failure | Retry only idempotent operations with the same key; check final state |

Authentication failures use a JSON body with `status`, `error`, `code` and `message`. For example:

```json
{
  "status": 401,
  "error": "Unauthorized",
  "code": "AUTHENTICATION_REQUIRED",
  "message": "Your session has expired or is missing. Please sign in again."
}
```

Access-denied responses use `ACCESS_DENIED`. Other exception and validation responses may use Spring's configured error representation; consult the generated OpenAPI response definitions and the actual response for the specific operation rather than assuming every error has the same JSON shape.

## 6. Environment configuration

Set secrets in the backend environment (for example, the EC2 environment file or deployment secret store). Never commit real values or expose provider secrets in frontend `NEXT_PUBLIC_*` variables.

| Variable | Purpose |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL connection |
| `PORT` / `SERVER_PORT` | HTTP listening port |
| `CORS_ALLOWED_ORIGINS` | Exact allowed browser origins |
| `JWT_SECRET` | Unique base64-encoded JWT signing key |
| `JWT_EXPIRATION_MS` | Standard access-token lifetime |
| `JWT_REMEMBER_ME_EXPIRATION_MS` | Remember-me token lifetime |
| `DB_POOL_MAX_SIZE` | Hikari maximum pool size (default 10) |
| `DB_POOL_MIN_IDLE` | Hikari minimum idle connections (default 2) |
| `DB_POOL_CONNECTION_TIMEOUT_MS` | Pool connection timeout |
| `DB_POOL_IDLE_TIMEOUT_MS` | Pool idle timeout |
| `DB_POOL_MAX_LIFETIME_MS` | Pool max connection lifetime |
| `DB_POOL_KEEPALIVE_MS` | Pool keepalive interval |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` | SMTP relay |
| `MAIL_FROM`, `MAIL_FROM_NAME` | Sender identity |
| `MAIL_SMTP_AUTH`, `MAIL_SMTP_STARTTLS`, `MAIL_SMTP_SSL_ENABLE` | SMTP transport security |
| `FRONTEND_BASE_URL` | Frontend URL used in account-action links |
| `FLW_BASE_URL` | Flutterwave API base URL |
| `FLW_SECRET_KEY` | Flutterwave server-side secret |
| `FLW_WEBHOOK_SECRET_HASH` | Flutterwave webhook `verif-hash` secret |
| `FLW_REDIRECT_URL` | Flutterwave checkout return URL |
| `DOJAH_WIDGET_ID` | Dojah EasyOnboard widget ID |
| `DOJAH_APP_ID` | Dojah public App ID |
| `DOJAH_PUBLIC_KEY` | Dojah public widget key |
| `DOJAH_WEBHOOK_SECRET` | Dojah raw-body HMAC webhook secret |
| `BENEFICIARY_DATA_ENCRYPTION_KEY` | Base64-encoded 32-byte AES-256-GCM key |
| `BENEFICIARY_DATA_HASH_KEY` | Separate base64-encoded 32-byte HMAC key |
| `PROFILE_PHOTOS_DIRECTORY` | Profile photo storage directory |
| `APP_SALARY_REMINDER_INTERVAL_MS` | Payday reminder polling interval |
| `APP_SALARY_REMINDER_INITIAL_DELAY_MS` | Initial reminder polling delay |

See [Provider integrations](PROVIDER-INTEGRATIONS.md) for provider setup, webhook configuration and key handling. See [Admin access](ADMIN-ACCESS.md) for admin provisioning guidance.

## 7. Financial safety and integration notes

- A simulated deposit is not a provider-confirmed collection and never credits a wallet.
- A browser redirect or client-side callback is not proof of payment. Verify with Flutterwave server-to-server or process a valid signed webhook.
- Wallet and savings movements are ledger-backed; do not mutate balances directly from a client.
- Transfers require approved KYC and eligible funds. A pending/ambiguous provider response must be reconciled; do not assume failure or release reserved funds on a client timeout.
- Beneficiary account numbers are encrypted at rest and masked in normal API responses.
- KYC identifiers are sensitive personal information. Do not log them or include them in URLs.
- Webhooks must be treated as repeatable deliveries. Verify signatures and provider transaction state; processing must remain idempotent.
- Provider integrations in the repository do not by themselves mean the merchant account is production-enabled. Sandbox credentials, provider approvals, webhook subscriptions and end-to-end tests remain required before live-money operation.
- Do not advertise PaySplit as ready for live payouts until public HTTPS, CORS, provider reconciliation, reversal handling, duplicate-request behaviour and security controls have been tested end-to-end.

## 8. What is intentionally not promised by this reference

This guide documents routes present in the current backend controllers. It does not imply that every provider account is enabled, that the public EC2 HTTPS endpoint is currently verified, or that sandbox flows are production-cleared. Self-service account deletion is not included in the current route catalogue because it has not been verified as implemented.

For exact response fields, nested objects, enum values and generated validation constraints, the running OpenAPI schema at `/api-docs` is the contract. Keep this guide and the generated schema in sync whenever a controller or request/response DTO changes.
