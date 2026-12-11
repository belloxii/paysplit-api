# Permanent NGN collection accounts

## Endpoint

`POST /api/v1/virtual-accounts/permanent`

Authenticated endpoint. Requires an `Idempotency-Key` header and a validated body:

```json
{
  "identityType": "BVN",
  "identityNumber": "12345678901",
  "consent": true
}
```

- The user must have a Nigerian (`NG`) profile, a phone number, a first and last name, and the latest Dojah KYC session must be `APPROVED`.
- Consent is mandatory.
- Flutterwave creates a static NGN virtual account with `is_permanent: true`.
- One static account is allowed per PaySplit user. Repeated requests return the existing account.
- The response uses `accountType: STATIC`, `status: ACTIVE`, and `amountMinor: 0`. It is not a temporary amount-specific account.
- `GET /api/v1/virtual-accounts` returns both static and dynamic accounts, distinguished by `accountType`.

## Identity data handling

Flutterwave's static NGN account API requires the customer's BVN or NIN. PaySplit accepts the selected identifier only for this provisioning request, sends it to Flutterwave over the server-side HTTPS connection, and does not store it in the PaySplit database, response, or application audit metadata. The idempotency fingerprint contains the user ID and identifier type only; it deliberately excludes the 11-digit identifier because hashing a low-entropy identifier would not protect it against guessing.

The browser form must not persist the identifier in local storage/session storage, analytics, error reports, or application logs. It must clear the input after submission. Do not enable request-body logging on this endpoint. Only collect the identifier after the user has completed provider KYC and explicitly consented.

## Incoming transfers

A static account can receive multiple transfers. Each webhook is verified against Flutterwave's transaction verification API. For static accounts, the verified transaction amount may vary; each transaction is recorded with a unique provider transaction reference (`FLW-VA-{transactionId}`) so repeat transfers to the same account do not collide in the deposit idempotency key. The static account remains `ACTIVE` after a successful deposit.

Dynamic accounts retain exact-amount verification, single-use `PAID` behaviour, and their existing idempotency fingerprint.

## Provider setup and operational checks

- Configure the server-side Flutterwave sandbox secret key and webhook hash as already required by the integration.
- Confirm static NGN virtual-account capability is enabled for the merchant's Flutterwave account.
- Verify account creation and multiple incoming sandbox transfers with signed webhooks before enabling this flow in production.
- The role brief requires sandbox/test mode: clearly label test accounts and do not send real funds.
