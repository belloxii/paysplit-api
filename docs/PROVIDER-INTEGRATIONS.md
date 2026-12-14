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

## Dynamic bank-transfer collection accounts

The backend also exposes:

- `POST /api/v1/virtual-accounts` — authenticated; requires `Idempotency-Key` and a whole-naira `amountMinor`.
- `GET /api/v1/virtual-accounts` — lists only the signed-in user's collection accounts.

These are Flutterwave dynamic NGN virtual accounts, not permanent static accounts. They are created for a specific amount and expire after one hour by default. The `charge.completed` webhook is signature-checked and the transaction is verified server-to-server before the account is marked paid and the deposit is recorded. The provider's transaction reference is used to reconcile the incoming payment. See Flutterwave's [NGN virtual account guide](https://developer.flutterwave.com/docs/virtual-accounts/ngn).

### Permanent salary collection accounts

- `POST /api/v1/virtual-accounts/permanent` — authenticated; requires `Idempotency-Key`, approved Dojah KYC, Nigerian profile details, an 11-digit BVN or NIN, and explicit consent.
- One reusable static NGN account is provisioned per PaySplit user. Repeated requests return the existing account.
- Flutterwave must have static NGN virtual-account capability enabled for the merchant. Confirm this in the merchant sandbox before testing.
- Static accounts accept variable incoming transfer amounts. Each incoming transfer is verified server-to-server and recorded using its unique Flutterwave transaction ID, so multiple salary deposits can be received by the same account.
- The raw BVN/NIN is sent to Flutterwave only for provisioning and is not stored in PaySplit. The browser must not persist it in local storage, analytics or error reports.
- The account remains active after an incoming transfer. Dynamic amount-specific accounts retain their one-hour expiry and single-use semantics.
- See [Permanent collection-account implementation and data handling](https://github.com/belloxii/paysplit-api/blob/main/docs/STATIC-COLLECTION-ACCOUNT.md).

## Beneficiaries and bank account resolution

The backend exposes:

- `GET /api/v1/beneficiaries/banks` — fetches Flutterwave's Nigerian bank directory.
- `POST /api/v1/beneficiaries/resolve` — resolves a 10-digit account number and bank code with Flutterwave.
- `POST /api/v1/beneficiaries` — re-resolves the account server-side and creates a Flutterwave beneficiary. This requires an APPROVED Dojah KYC session.
- `GET /api/v1/beneficiaries` — returns the current user's saved beneficiaries with masked account numbers.

Account numbers are encrypted at rest with AES-256-GCM. A separate HMAC-SHA256 key is used for duplicate detection. Configure two independently generated base64-encoded 32-byte secrets:

- `BENEFICIARY_DATA_ENCRYPTION_KEY`
- `BENEFICIARY_DATA_HASH_KEY`

Generate each independently with `openssl rand -base64 32`. Keep both only in backend deployment secrets. If either key is lost, stored account numbers cannot be decrypted; maintain secure backups and a rotation plan.

Beneficiary creation does not itself initiate a payout. A saved beneficiary can be selected as a destination in an allocation rule or used in an authenticated wallet-backed transfer, subject to KYC, sufficient funds, idempotency and provider verification.

## Internal wallets and bank payouts

Verified Flutterwave collections are posted into the user's internal NGN wallet ledger. The Available wallet receives the verified amount; each configured allocation is moved into its own savings bucket. Every movement is represented by a separate append-only ledger entry. Simulated deposits do not credit wallets.

The backend exposes:

- `GET /api/v1/wallets` — returns the authenticated user's wallet buckets and balances.
- `POST /api/v1/transfers` — initiates a whole-naira transfer from one of the user's wallet buckets to one of their saved beneficiaries. Requires `Idempotency-Key`, approved KYC and sufficient wallet funds.
- `GET /api/v1/transfers` — lists only the authenticated user's transfers.

The payout service reserves wallet funds before calling Flutterwave. It uses a unique merchant reference for reconciliation. It does not release a reservation on an ambiguous network response; those transfers remain `PENDING_REVIEW` until reconciled. The signed Flutterwave `transfer.completed` webhook triggers a server-side GET verification. Successful transfers remain debited; failed transfers are refunded to the original wallet with an idempotent ledger credit.

The current implementation uses Flutterwave v3 transfer endpoints. Configure and test transfer permissions and available merchant balance in Flutterwave Sandbox before exercising payouts. Do not enable live payouts until reconciliation, webhook delivery, reversals and support procedures have been tested.

## Manual allocation and statements

Automatic allocation is posted when a Flutterwave collection is verified. The user can also call `POST /api/v1/wallets/allocations` with an amount and `Idempotency-Key` to execute the same enabled rules against existing Available wallet funds. Savings allocations move to their destination wallets; beneficiary allocations are moved to the Pending payouts wallet and queued for the shared idempotent payout dispatcher. Any unallocated remainder stays in Available. Manual salary-cycle runs use this same allocation service. Manual runs also support beneficiary rules: payout amounts are transferred from Available into the Pending payouts wallet, recorded as allocation entries, and submitted to the same KYC-gated, idempotent payout dispatcher used by verified salary deposits. Funds remain ring-fenced until provider completion or refund.

`GET /api/v1/wallets/statement?from=YYYY-MM-DD&to=YYYY-MM-DD` returns a date-bounded CSV of the authenticated user's wallet ledger entries. The range is limited to 366 days.
- `GET /api/v1/wallets/statement.pdf?from=YYYY-MM-DD&to=YYYY-MM-DD` returns a date-bounded PDF statement for the same authenticated ledger entries. Both formats enforce a maximum 366-day range and reject future dates.

## In-app notifications

`GET /api/v1/notifications` lists the signed-in user's notifications and `POST /api/v1/notifications/{id}/read` marks an owned notification as read. Verified deposits, KYC status changes and payout transfer outcomes create in-app notifications. SMTP email delivery is implemented for account verification, password reset and opted-in email notifications when the relay environment variables are configured. SMS delivery is not connected.


## Automatic beneficiary payouts from salary allocations

Allocation rules support `LABEL` (legacy internal savings destination), `WALLET`, and `BENEFICIARY`. A beneficiary rule must reference a beneficiary owned by the authenticated user. After a Flutterwave collection is verified server-to-server, the allocation run persists destination metadata. Savings allocations are posted to internal wallet buckets; beneficiary amounts are moved from spendable Available funds into a separate Pending payouts wallet and enter a persisted payout queue.

The scheduled payout dispatcher uses the stable allocation-entry ID as its idempotency key and calls the same KYC-gated Flutterwave transfer service used by manual payouts. The transfer is debited from Pending payouts before provider initiation, preventing manual transfers from spending earmarked salary funds. A KYC-blocked payout remains ring-fenced in Pending payouts and is retried after KYC approval; verified failed transfers are refunded to Available. Provider-pending and ambiguous outcomes retain their reservation until server-side verification resolves them. Failed, verified transfers are refunded by the transfer service and the allocation run is marked completed with exceptions.

The dispatcher defaults to a 15-second interval and can be configured with `APP_PAYOUT_DISPATCH_INTERVAL_MS`. Manual wallet splits intentionally reject enabled beneficiary payout rules; beneficiary payouts are initiated from verified salary deposits only.

## PaySplit SMTP email processor

PaySplit owns the application email-processing layer and sends through a standard SMTP relay using Spring's JavaMail transport. All account-action messages use the same delivery service, branded HTML wrapper and plain-text alternative. The processor validates configuration before issuing verification/reset tokens and retries a transient SMTP send failure once. It does not store SMTP credentials or email content in the database.

Configure these backend environment variables only in the API host's secret/environment settings:

- `MAIL_HOST` — SMTP server hostname.
- `MAIL_PORT` — usually 587 for STARTTLS or 465 for implicit TLS.
- `MAIL_USERNAME` — SMTP login.
- `MAIL_PASSWORD` — SMTP password or provider-generated app password.
- `MAIL_FROM` — verified sender email address.
- `MAIL_FROM_NAME` — sender display name (defaults to PaySplit).
- `MAIL_SMTP_AUTH` — `true` when the relay requires authentication (default true).
- `MAIL_SMTP_STARTTLS` — `true` for STARTTLS (default true; normally use with port 587).
- `MAIL_SMTP_SSL_ENABLE` — `true` for implicit TLS (default false; normally use with port 465).

Use the TLS mode and port specified by the SMTP provider; do not enable implicit SSL and STARTTLS simultaneously. Verify the sender domain/address with the provider and publish its required SPF/DKIM (and DMARC where available) DNS records before production delivery. Never commit credentials, paste passwords into GitHub issues, or put SMTP secrets in frontend/Vercel variables. For local development, use a sandbox SMTP inbox. Account verification and password reset return a service-unavailable response until SMTP host, username and password are configured.

This processor is an SMTP transport and message renderer, not a mailbox host or an email-provider replacement. SMTP relay credentials must be issued by the email service you choose.
