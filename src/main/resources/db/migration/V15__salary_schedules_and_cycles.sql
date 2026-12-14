CREATE TABLE salary_schedule (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE REFERENCES app_user(id) ON DELETE CASCADE,
    frequency VARCHAR(20) NOT NULL CHECK (frequency IN ('MONTHLY', 'BIWEEKLY', 'WEEKLY')),
    next_pay_date DATE NOT NULL,
    pay_day_of_month INTEGER NOT NULL CHECK (pay_day_of_month BETWEEN 1 AND 31),
    expected_amount_minor BIGINT CHECK (expected_amount_minor IS NULL OR expected_amount_minor > 0),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    notes VARCHAR(240),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE salary_cycle (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    schedule_id UUID REFERENCES salary_schedule(id) ON DELETE SET NULL,
    deposit_id UUID UNIQUE REFERENCES deposit(id) ON DELETE SET NULL,
    manual_allocation_run_id UUID UNIQUE REFERENCES manual_allocation_run(id) ON DELETE SET NULL,
    cycle_date DATE NOT NULL,
    execution_type VARCHAR(20) NOT NULL CHECK (execution_type IN ('VERIFIED_DEPOSIT', 'MANUAL')),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    allocated_minor BIGINT NOT NULL CHECK (allocated_minor >= 0),
    remaining_minor BIGINT NOT NULL CHECK (remaining_minor >= 0),
    status VARCHAR(30) NOT NULL,
    idempotency_key VARCHAR(160) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_salary_cycle_user_idempotency UNIQUE (user_id, idempotency_key),
    CONSTRAINT ck_salary_cycle_funding_source CHECK (
        (execution_type = 'VERIFIED_DEPOSIT' AND deposit_id IS NOT NULL AND manual_allocation_run_id IS NULL)
        OR (execution_type = 'MANUAL' AND manual_allocation_run_id IS NOT NULL AND deposit_id IS NULL)
    )
);
CREATE INDEX idx_salary_cycle_user_processed ON salary_cycle(user_id, processed_at DESC);
