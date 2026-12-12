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