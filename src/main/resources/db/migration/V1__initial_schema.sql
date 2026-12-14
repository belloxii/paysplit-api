CREATE TABLE app_user (
    id UUID PRIMARY KEY,
    email VARCHAR(320) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE allocation_rule (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id),
    name VARCHAR(100) NOT NULL,
    rule_type VARCHAR(20) NOT NULL CHECK (rule_type IN ('FIXED', 'PERCENTAGE')),
    value BIGINT NOT NULL CHECK (value > 0),
    currency CHAR(3) NOT NULL DEFAULT 'NGN',
    priority INTEGER NOT NULL DEFAULT 0,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    destination_type VARCHAR(30) NOT NULL DEFAULT 'LABEL',
    destination_reference VARCHAR(160),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_allocation_rule_user_priority
    ON allocation_rule(user_id, priority, created_at);

CREATE TABLE deposit (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    currency CHAR(3) NOT NULL,
    source VARCHAR(40) NOT NULL,
    external_reference VARCHAR(160),
    idempotency_key VARCHAR(160) NOT NULL,
    payload_fingerprint VARCHAR(128) NOT NULL,
    status VARCHAR(30) NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, idempotency_key)
);

CREATE INDEX idx_deposit_user_received
    ON deposit(user_id, received_at DESC);

CREATE TABLE allocation_run (
    id UUID PRIMARY KEY,
    deposit_id UUID NOT NULL UNIQUE REFERENCES deposit(id),
    user_id UUID NOT NULL REFERENCES app_user(id),
    total_allocated_minor BIGINT NOT NULL DEFAULT 0 CHECK (total_allocated_minor >= 0),
    remaining_minor BIGINT NOT NULL CHECK (remaining_minor >= 0),
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE allocation_entry (
    id UUID PRIMARY KEY,
    allocation_run_id UUID NOT NULL REFERENCES allocation_run(id),
    rule_id UUID REFERENCES allocation_rule(id),
    destination_name VARCHAR(100) NOT NULL,
    amount_minor BIGINT NOT NULL CHECK (amount_minor >= 0),
    currency CHAR(3) NOT NULL,
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_allocation_entry_run
    ON allocation_entry(allocation_run_id);

CREATE TABLE audit_event (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id),
    aggregate_type VARCHAR(50) NOT NULL,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_audit_event_aggregate
    ON audit_event(aggregate_type, aggregate_id, occurred_at);
