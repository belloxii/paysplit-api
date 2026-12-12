ALTER TABLE payment_intent
    ADD COLUMN admin_initiated_by UUID REFERENCES app_user(id) ON DELETE SET NULL;

CREATE INDEX idx_payment_intent_admin_runs
    ON payment_intent (created_at DESC)
    WHERE admin_initiated_by IS NOT NULL;
