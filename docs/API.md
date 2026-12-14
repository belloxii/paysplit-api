# PaySplit API documentation

The API is documented from the Spring MVC controllers and request/response validation metadata.

## Deployed application status

- Frontend: https://paysplit-finance.vercel.app/
- Backend: Spring Boot 3.5.7 is running as a systemd service on AWS EC2 and listens internally on port 8080.
- Database: Neon PostgreSQL connection succeeded; Flyway validated 40 migrations and applied migrations 39 and 40.
- Public API hostname: not yet confirmed. Nginx is installed, but public reverse-proxy and HTTPS configuration still need to be completed and verified.

The frontend must use an absolute HTTPS API URL ending in `/api/v1`. The backend CORS allowlist must include the exact frontend origin `https://paysplit-finance.vercel.app`. Do not call the EC2 IP over plain HTTP from the HTTPS frontend.

## Interactive documentation

After starting the API locally:

- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/api-docs`
- Health/readiness: `http://localhost:8080/actuator/health`
- Liveness: `http://localhost:8080/actuator/health/liveness`
- Readiness: `http://localhost:8080/actuator/health/readiness`

The OpenAPI UI is public so developers can inspect the contract. Protected operations still require a valid PaySplit JWT. Use the **Authorize** control with the access token; do not paste the word `Bearer` unless the UI specifically requests it. Dojah and Flutterwave webhooks use provider signature verification instead of user JWTs.

## Frontend connection configuration

Set the frontend environment variable `NEXT_PUBLIC_API_BASE_URL` to the absolute backend URL including the API prefix, for example:

```env
NEXT_PUBLIC_API_BASE_URL=https://<your-api-host>/api/v1
```

The value above is a template, not a live endpoint. Do not use a relative path or a bare IP address. Because the frontend is served over HTTPS, the API must also be reachable over HTTPS to avoid browser mixed-content blocking.

On the backend, configure `CORS_ALLOWED_ORIGINS` with the exact frontend origin:

```env
CORS_ALLOWED_ORIGINS=https://paysplit-finance.vercel.app
```

If the application already allows additional development origins, preserve them using the delimiter format supported by the backend configuration. Restart the backend after changing its environment file. Redeploy the frontend after changing its Vercel environment variable.

## Authentication and email verification

New registrations create an unverified account and send a one-time verification link/code. Registration does not issue a bearer token. The user must verify the address and then sign in before starting authenticated onboarding.

| Method | Route | Purpose |
|---|---|---|
| POST | `/api/v1/auth/register` | Create an account and send email verification |
| POST | `/api/v1/auth/email-verification/request` | Send or resend a verification link/code |
| POST | `/api/v1/auth/email-verification/confirm` | Confirm the one-time token from the email link |
| POST | `/api/v1/auth/email-verification/confirm-otp` | Confirm the six-digit one-time code |
| POST | `/api/v1/auth/login` | Authenticate a verified account and issue a JWT |

Verification links expire after 24 hours and can only be used once; OTP expiry is controlled by the backend verification flow. The resend endpoint returns a generic accepted response so it does not disclose whether an email address has an account. SMTP must be configured with valid relay settings; registration cannot complete successfully if required email delivery configuration is missing.

Existing accounts are handled by the relevant rollout migration so the email-verification requirement does not unexpectedly lock out existing users. Accounts registered after enforcement must verify their email before login.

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

Authenticated users can download their profile, KYC status and safe Dojah provider summary, salary schedule, notification preferences, salary collection account, wallets, beneficiaries, split rules, deposits and transfers from `GET /api/v1/profile/export`. The export is audited and contains the user's own beneficiary and salary-account numbers. It does not include password hashes, authentication tokens, or raw identity-provider payloads. Store the downloaded file securely.

## Administrator operations

All `/api/v1/admin/**` routes require an authenticated account with the `ADMIN` role.

| Method | Route | Purpose |
|---|---|---|
| GET | `/api/v1/admin/overview` | Platform totals, KYC status and confirmed salary collection totals |
| GET | `/api/v1/admin/users?query=&status=VERIFIED&page=0&size=20` | Search and paginate users |
| GET | `/api/v1/admin/users/{userId}` | Inspect masked salary account, wallet activity, beneficiaries, split rules and safe KYC review metadata |
| GET | `/api/v1/admin/salary-deposits?page=0&size=5` | List recent confirmed customer salary collections |
| GET | `/api/v1/admin/kyc/reviews` | List KYC sessions awaiting manual review |
| POST | `/api/v1/admin/kyc/reviews/{sessionId}/decision` | Approve or reject a pending review with a required reason |
| POST | `/api/v1/admin/salary-payins` | Initiate a Flutterwave sandbox salary pay-in for an eligible user |

The KYC review response includes only safe provider status and verification summaries. It deliberately excludes BVN/NIN values, selfie media and signed provider document URLs. Manual decisions record the administrator, timestamp and reason, and trigger an in-app notification plus a transactional email attempt.

Beneficiary creation accepts an optional category: `FAMILY`, `BILLS`, `SAVINGS`, `EDUCATION`, `HEALTH`, `BUSINESS` or `OTHER`. If omitted, the API stores `OTHER`.
