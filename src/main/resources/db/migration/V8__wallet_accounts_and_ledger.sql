CREATE TABLE wallet_account (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id),
    name VARCHAR(100) NOT NULL,
    type VARCHAR(20) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'NGN',
    balance_minor BIGINT NOT NULL DEFAULT 0 CHECK (balance_minor >= 0),
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, name)
);
CREATE TABLE wallet_ledger_entry (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id),
    wallet_account_id UUID NOT NULL REFERENCES wallet_account(id),
    entry_type VARCHAR(12) NOT NULL,
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'NGN',
    reference_type VARCHAR(30) NOT NULL,
    reference_id UUID NOT NULL,
    idempotency_key VARCHAR(160) NOT NULL,
    description VARCHAR(180) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, idempotency_key)
);
CREATE INDEX idx_wallet_account_user ON wallet_account(user_id, created_at);
CREATE INDEX idx_wallet_ledger_user_created ON wallet_ledger_entry(user_id, created_at DESC);
