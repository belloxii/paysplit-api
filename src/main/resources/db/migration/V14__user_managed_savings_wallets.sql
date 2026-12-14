CREATE TABLE savings_wallet_metadata (
    wallet_account_id UUID PRIMARY KEY REFERENCES wallet_account(id) ON DELETE RESTRICT,
    user_id UUID NOT NULL REFERENCES app_user(id),
    category VARCHAR(30) NOT NULL DEFAULT 'GENERAL',
    target_minor BIGINT CHECK (target_minor IS NULL OR target_minor > 0),
    description VARCHAR(240),
    archived BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_savings_wallet_user_active
    ON savings_wallet_metadata(user_id, archived, created_at);
CREATE UNIQUE INDEX uq_allocation_rule_wallet_destination
    ON allocation_rule(user_id, destination_reference)
    WHERE destination_type = 'WALLET' AND destination_reference IS NOT NULL;
