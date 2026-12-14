# PaySplit API documentation

The API is documented from the Spring MVC controllers and request/response validation metadata.

## Interactive documentation

After starting the API:

- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/api-docs`
- Health/readiness: `http://localhost:8080/actuator/health`
- Liveness: `http://localhost:8080/actuator/health/liveness`
- Readiness: `http://localhost:8080/actuator/health/readiness`

The OpenAPI UI is public so developers can inspect the contract. Protected operations still require a valid PaySplit JWT. Use the **Authorize** control with the access token; do not paste the word `Bearer` unless the UI specifically requests it. Dojah and Flutterwave webhooks use provider signature verification instead of user JWTs.

## Authentication and email verification

New registrations create an unverified account and send a one-time verification link. Registration does not issue a bearer token. The user must open the link and then sign in before starting Basic Profile onboarding.

| Method | Route | Purpose |
|---|---|---|
| POST | `/api/v1/auth/register` | Create an account and send its verification link; returns a message, not a JWT |
| POST | `/api/v1/auth/email-verification/request` | Send or resend a verification link for an email address |
| POST | `/api/v1/auth/email-verification/confirm` | Confirm the one-time token from the email link |
| POST | `/api/v1/auth/login` | Authenticate a verified account and issue a JWT |

Verification links expire after 24 hours and can only be used once. The resend endpoint returns a generic accepted response so it does not disclose whether an email address has an account. SMTP must be configured with `MAIL_HOST`, `MAIL_USERNAME` and `MAIL_PASSWORD`; registration returns HTTP 503 when the SMTP integration is not configured.

Existing accounts are marked verified by the rollout migration so the new requirement does not lock out current users. Accounts registered after the migration must verify their email before login.

## Rate limits

The API applies fixed-window, per-client-IP limits:

| Route group | Limit |
|---|---:|
| Authentication (`/api/v1/auth/**`) | 10 requests/minute |
| Transfers, payments, KYC, profile export, beneficiaries, virtual accounts, wallets and salary schedule | 30 requests/minute |
| Administrator operations | 60 requests/minute |

Provider webhooks, health probes and CORS preflight requests are exempt so legitimate provider retries are not throttled by this application-level limiter. Responses that exceed a limit return HTTP 429 with `Retry-After`, `X-RateLimit-Limit` and `X-RateLimit-Remaining` headers.

The limiter is in-memory and applies per application instance. A horizontally scaled production deployment should move the buckets to a shared store (for example Redis) and configure trusted proxy handling before relying on client IP limits across instances.

## Privacy and data export

Authenticated users can download their profile, KYC status and safe Dojah provider summary (ID type, AML, identity and liveness outcomes), salary schedule, notification preferences, salary collection account, wallets, beneficiaries, split rules, deposits and transfers from `GET /api/v1/profile/export`. The export is audited and contains the user's own beneficiary and salary-account numbers. It does not include password hashes, authentication tokens, or raw identity-provider payloads. Store the downloaded file securely.

## Administrator operations

All `/api/v1/admin/**` routes require an authenticated account with the `ADMIN` role.

| Method | Route | Purpose |
|---|---|---|
| GET | `/api/v1/admin/overview` | Platform totals, KYC status and confirmed salary collection totals |
| GET | `/api/v1/admin/users?query=&status=VERIFIED&page=0&size=20` | Search and paginate users; `status` may be `VERIFIED` or `UNVERIFIED` |
| GET | `/api/v1/admin/users/{userId}` | Inspect masked salary account, wallet goals/activity, beneficiaries, split rules and safe KYC review metadata |
| GET | `/api/v1/admin/salary-deposits?page=0&size=5` | List recent confirmed customer salary collections |
| GET | `/api/v1/admin/kyc/reviews` | List KYC sessions awaiting manual review |
| POST | `/api/v1/admin/kyc/reviews/{sessionId}/decision` | Approve or reject a pending review with a required reason |
| POST | `/api/v1/admin/salary-payins` | Initiate a Flutterwave sandbox salary pay-in for an eligible user |

The KYC review response includes only the provider status, government ID type, overall check status, AML status, identity-check status and liveness status. It deliberately excludes BVN/NIN values, selfie media and signed provider document URLs. Manual decisions record the administrator, timestamp and reason, and trigger an in-app notification plus a transactional email attempt.

Beneficiary creation accepts an optional `category`: `FAMILY`, `BILLS`, `SAVINGS`, `EDUCATION`, `HEALTH`, `BUSINESS` or `OTHER`. If omitted, the API stores `OTHER`.
