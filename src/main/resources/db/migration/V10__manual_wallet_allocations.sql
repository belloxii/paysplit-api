CREATE TABLE manual_allocation_run (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id),
    wallet_account_id UUID NOT NULL REFERENCES wallet_account(id),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    total_allocated_minor BIGINT NOT NULL CHECK (total_allocated_minor >= 0),
    remaining_minor BIGINT NOT NULL CHECK (remaining_minor >= 0),
    idempotency_key VARCHAR(160) NOT NULL,
    payload_fingerprint VARCHAR(128) NOT NULL,
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, idempotency_key)
);
CREATE TABLE manual_allocation_entry (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES manual_allocation_run(id),
    rule_id UUID,
    destination_name VARCHAR(100) NOT NULL,
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_manual_allocation_user_created ON manual_allocation_run(user_id, created_at DESC);
