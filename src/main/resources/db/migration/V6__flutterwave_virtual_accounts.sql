CREATE TABLE virtual_account (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id),
    tx_ref VARCHAR(80) NOT NULL UNIQUE,
    idempotency_key VARCHAR(160) NOT NULL,
    payload_fingerprint VARCHAR(128) NOT NULL,
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'NGN',
    account_number VARCHAR(20) NOT NULL,
    bank_name VARCHAR(120) NOT NULL,
    provider_reference VARCHAR(100),
    expiry_date VARCHAR(80),
    note VARCHAR(255),
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, idempotency_key)
);
CREATE INDEX idx_virtual_account_user_created ON virtual_account(user_id, created_at DESC);
