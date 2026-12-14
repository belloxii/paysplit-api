# Phase 5 — Admin operations console

## Purpose

Phase 5 adds a restricted operational view required by the PaySplit PRD. It gives authorised administrators visibility into platform-level onboarding and payment health and a safe, read-only view of an individual user's recent financial activity.

## Delivered

- A persisted `USER` / `ADMIN` role on user accounts. New registrations always receive `USER`.
- Admin-only API routes protected by Spring Security role checks; ordinary users receive HTTP 403.
- Platform overview counts for users, approved/unverified KYC, successful verified Flutterwave deposits and pending/failed payouts.
- Searchable, paginated user directory.
- User inspection with latest KYC status, temporary funding-account record flag, recent deposit records, recent transfer records and wallet balances.
- Admin user-inspection access is written to the existing audit log.
- A responsive admin page in the web app. It uses live API data and displays clear loading, empty and error states.
- No simulated deposit, client callback or unverified provider event is treated as confirmed salary income.

## Security and operating model

- Public registration cannot request or assign the `ADMIN` role.
- Provision the first administrator out of band using a trusted database session after verifying the operator's identity:

  ```sql
  UPDATE app_user SET role = 'ADMIN' WHERE email = 'operator@example.com';
  ```

- Do not expose a public role-management endpoint. Restrict database access and record who receives administrator access.
- The admin endpoints are read-only. They do not create deposits, approve KYC, edit wallets, retry transfers or initiate payouts.
- Sensitive beneficiary account numbers and raw KYC payloads are never returned.
- The user detail endpoint records an `ADMIN_USER_VIEWED` audit event.

## API

All routes require a JWT whose database-backed principal has the `ADMIN` role.

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/api/v1/admin/overview` | Platform operational summary |
| GET | `/api/v1/admin/users?query=&page=0&size=20` | Searchable paginated user directory |
| GET | `/api/v1/admin/users/{userId}` | Safe user summary, recent deposits/transfers and wallet balances |

Amounts are returned in integer kobo. The verified salary total includes only deposits with source `FLUTTERWAVE` and status `SUCCESSFUL`.

## Migration

Flyway migration `V17__admin_roles.sql` adds a constrained role column defaulting to `USER`.

## Not included

- Admin-initiated salary test pay-ins.
- Manual KYC decisions, payout retries, refunds or balance adjustments.
- Admin password reset, MFA or a separate admin identity provider.
- Email/SMS delivery and production deployment.

These operations require additional authorisation, provider-side reconciliation, audit controls and operational policy. They must not be added as shortcuts to the read-only console.

## Verification

Run backend verification and container build:

```bash
mvn -B verify
docker build -t paysplit-api:phase-5 .
```

Run frontend quality checks:

```bash
pnpm --filter @paysplit/web lint
pnpm --filter @paysplit/web typecheck
pnpm --filter @paysplit/web build
```
