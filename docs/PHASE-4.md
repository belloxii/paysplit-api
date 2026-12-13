# Phase 4 — KYC and restricted-action security

## Purpose

Harden the Dojah verification lifecycle and ensure that identity verification is authoritative before users can perform sensitive money-moving actions.

## Delivered in this phase

- Dojah callbacks are authenticated using the configured webhook secret and an HMAC-SHA256 signature over the exact raw request body. Invalid or missing signatures are rejected before JSON parsing or business processing.
- KYC webhook processing now obtains a PostgreSQL pessimistic write lock by provider reference. Concurrent provider callbacks serialize with administrator review decisions.
- Terminal KYC outcomes are immutable. Late callbacks cannot overwrite APPROVED, REJECTED, FAILED, ABANDONED, or NEEDS_REVIEW states, including a decision already made by an administrator.
- Non-terminal transitions are monotonic: an out-of-order ongoing callback cannot move a session backwards after it has reached PENDING.
- A completed widget flow is not itself proof of successful KYC. Automatic approval requires explicit successful overall status, AML screening, identity checks, liveness, and a match between the captured NIN/BVN and identity evidence returned by Dojah. Missing or mismatched identity evidence is routed to manual review.
- KYC start requests validate the selected identity type, exact 11-digit identity value, and explicit consent at the service boundary as well as the request-validation boundary.
- An already-approved KYC session cannot be restarted in a way that silently replaces its captured identity data.
- Administrator decisions remain restricted to NEEDS_REVIEW sessions, require a reason, are serialized with webhook processing, and are recorded in the audit log with a user notification. An explicit captured-identity mismatch cannot be manually approved; the user must be asked to restart verification with the correct identity.
- Existing restricted-action checks were regression-tested: manual wallet allocation is denied unless the latest KYC session is APPROVED. Bank transfers and permanent salary collection account provisioning also enforce approved KYC in their service layer.

## Restricted actions

The backend must continue to enforce KYC regardless of frontend visibility:

- Bank transfers and beneficiary payout execution; regression tests prove a user awaiting KYC review cannot reserve funds or create a payout.
- Manual wallet allocation / Run Now.
- Allocation rules cannot be enabled until the latest KYC session is APPROVED; new rules requested as enabled are saved disabled before approval.
- Permanent salary collection account provisioning.
- Administrator salary test pay-ins for a target employee.

Beneficiary setup may remain available before KYC so users can prepare recipients, but no payout can execute until KYC is approved.

## Verification

Regression tests cover:

- Valid and invalid Dojah webhook signatures.
- Failed AML results entering manual review.
- Captured identity mismatch entering manual review even when other checks pass.
- Delayed/out-of-order webhook events not regressing a pending session.
- Late provider callbacks not overwriting an administrator's decision.
- Approved sessions not being restarted to replace captured identity.
- Manual allocation being blocked without approved KYC.
- Bank transfers being blocked before beneficiary lookup or wallet reservation when KYC is not approved.
- New allocation rules remaining disabled until KYC approval.
- Existing manual-review authorization, reason, and duplicate-decision controls.
- Manual approval being rejected when the captured identity explicitly mismatches Dojah evidence.

No database migration is required for these changes.

## Operational configuration

Set DOJAH_WEBHOOK_SECRET to the secret used to authenticate Dojah webhook requests. Keep it server-side; never expose it to the browser. Configure the webhook URL as:

```
POST /api/v1/webhooks/dojah/kyc
```

The current handler expects the x-dojah-signature header to contain the hexadecimal HMAC-SHA256 digest of the exact raw request body. Confirm that the signature format configured by the Dojah account matches this contract before enabling production traffic.

## Still requires provider-side acceptance

- Run a real Dojah sandbox verification for both NIN and BVN and confirm the exact webhook signature header and payload shape.
- Exercise AML pass, AML flag, liveness failure, identity mismatch, abandoned flow, webhook retry, and delayed webhook cases using the account's configured EasyOnboard flow.
- Confirm the webhook endpoint is reachable over HTTPS and the provider sends the expected signature.
- Confirm admin manual-review decisions against real provider evidence.

Passing automated tests does not certify the external Dojah sandbox or production account configuration.