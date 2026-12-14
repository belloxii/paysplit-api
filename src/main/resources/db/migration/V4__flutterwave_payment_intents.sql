CREATE TABLE payment_intent (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id),
    tx_ref VARCHAR(80) NOT NULL UNIQUE,
    idempotency_key VARCHAR(160) NOT NULL,
    payload_fingerprint VARCHAR(128) NOT NULL,
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'NGN',
    status VARCHAR(30) NOT NULL,
    checkout_url TEXT,
    provider_transaction_id VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, idempotency_key)
);
CREATE INDEX idx_payment_intent_user_created ON payment_intent(user_id, created_at DESC);
