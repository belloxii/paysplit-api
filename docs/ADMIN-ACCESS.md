# Provisioning PaySplit administrator access

Administrator privileges are never granted during public registration. New accounts are created with the `USER` role, and the backend protects every `/api/v1/admin/**` endpoint with role-based authorization.

## Grant access

1. Have the intended administrator register normally and verify their email.
2. Back up the database or use the managed database console with an authorized operator account.
3. Open `scripts/promote-admin.sql`, replace the email placeholder with the exact registered account email, and run the script manually in a trusted PostgreSQL console.
4. Confirm the verification query shows the intended account with `role = ADMIN`.
5. Sign out and sign back in so the next access token reflects the updated role.
6. Open `/admin`. The admin shell checks access before rendering the workspace; the API independently enforces the ADMIN role.

## Revoke access

Use an authorized database console to set the account's role back to `USER`, update `updated_at`, and ask the user to sign out and sign back in. Review audit records for any privileged actions performed by the account.

## Security rules

- Do not create a public admin-registration endpoint.
- Do not store admin passwords or credentials in SQL scripts.
- Do not commit a real administrator email, password, token, or database URL.
- Restrict database console access to trusted operators and audit the change.
