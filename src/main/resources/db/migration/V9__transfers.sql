CREATE TABLE payout_transfer (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id),
    beneficiary_id UUID NOT NULL REFERENCES beneficiary(id),
    wallet_account_id UUID NOT NULL REFERENCES wallet_account(id),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'NGN',
    reference VARCHAR(80) NOT NULL UNIQUE,
    idempotency_key VARCHAR(160) NOT NULL,
    payload_fingerprint VARCHAR(128) NOT NULL,
    provider_transfer_id VARCHAR(80),
    status VARCHAR(30) NOT NULL,
    narration VARCHAR(180) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, idempotency_key)
);
CREATE INDEX idx_payout_transfer_user_created ON payout_transfer(user_id, created_at DESC);
