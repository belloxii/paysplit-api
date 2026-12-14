CREATE TABLE beneficiary (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id),
    provider_id VARCHAR(80) NOT NULL,
    bank_code VARCHAR(20) NOT NULL,
    bank_name VARCHAR(120) NOT NULL,
    account_name VARCHAR(120) NOT NULL,
    account_hash VARCHAR(64) NOT NULL,
    account_number_encrypted TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, account_hash),
    UNIQUE (provider_id)
);
CREATE INDEX idx_beneficiary_user_created ON beneficiary(user_id, created_at DESC);
