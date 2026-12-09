# Provider integrations

## Flutterwave collections

The backend exposes:

- `POST /api/v1/payments/flutterwave/checkout` — authenticated; requires `Idempotency-Key` and `amountMinor`.
- `GET /api/v1/payments/flutterwave/verify?txRef=...&transactionId=...` — authenticated; verifies directly with Flutterwave.
- `POST /api/v1/webhooks/flutterwave` — public ingress protected by the configured `verif-hash` shared secret and server-side transaction verification.

Configure the Flutterwave dashboard in test mode and set `FLW_SECRET_KEY`, `FLW_WEBHOOK_SECRET_HASH` and `FLW_REDIRECT_URL` on the backend. Point the webhook to the deployed API's `/api/v1/webhooks/flutterwave` endpoint. Never expose `FLW_SECRET_KEY` to the frontend.

A verified collection is recorded as a `FLUTTERWAVE` deposit. Its allocation entries are created with `PLANNED` status; no bank transfer or beneficiary payout is made by this flow.

## Dojah identity verification

The application uses Dojah EasyOnboard's hosted widget so identity document capture and liveness are handled by Dojah's interface.

### Dashboard setup

1. Create a Dojah Sandbox app.
2. Create and publish an EasyOnboard flow for Nigeria.
3. Configure the flow to include the required NIN and BVN verification steps and selfie/liveness checks. Confirm the selected checks and decision rules in the Dojah dashboard before testing.
4. Copy the published Widget ID, App ID and Public Key.
5. Under Developers → Webhooks, create a Sandbox `kyc_widget` subscription pointing to `https://YOUR_API_HOST/api/v1/webhooks/dojah/kyc`.
6. Copy the secret from that webhook subscription. This is a per-subscription webhook secret; it is not the Dojah API secret key.

### Backend configuration

Set these server-side variables:

- `DOJAH_WIDGET_ID`
- `DOJAH_APP_ID`
- `DOJAH_PUBLIC_KEY`
- `DOJAH_WEBHOOK_SECRET`

The App ID, public key and widget ID are returned to the authenticated browser because the widget requires them. The webhook secret is never returned. Do not add a Dojah API secret to the browser.

### Verification decision

The browser widget callback is for user experience only. It cannot approve an account. The backend accepts a Dojah result only after validating the HMAC-SHA256 signature in `x-dojah-signature` against the exact raw request body using the webhook subscription secret.

A Dojah `Completed` event is not automatically treated as approval. PaySplit checks the top-level result and the statuses of the returned verification steps. A completed flow with a failed check becomes `NEEDS_REVIEW`, not `APPROVED`. `Pending`, `Ongoing`, `Failed` and `Abandoned` remain separate states.

The KYC session table stores only the user's internal session, provider reference and decision status. The webhook payload (which may contain identity data) is not stored or logged by this integration.

## Sandbox and production separation

Use sandbox credentials, a sandbox widget and sandbox webhook subscriptions for development. Switch all keys, widget IDs and webhook secrets together when promoting to production. Confirm Dojah account approval, pricing and data-processing terms before live identity checks.
