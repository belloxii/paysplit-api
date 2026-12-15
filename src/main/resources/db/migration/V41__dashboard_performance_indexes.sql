-- Cover the dashboard's bounded recent-activity reads and six-month aggregates.
CREATE INDEX IF NOT EXISTS idx_deposit_user_received_at
    ON deposit (user_id, received_at DESC);

CREATE INDEX IF NOT EXISTS idx_deposit_user_verified_month
    ON deposit (user_id, received_at)
    WHERE status = 'SUCCESSFUL'
      AND source IN ('FLUTTERWAVE', 'FLUTTERWAVE_ADMIN_TEST');

CREATE INDEX IF NOT EXISTS idx_payout_transfer_user_created_at
    ON payout_transfer (user_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_payout_transfer_user_successful_month
    ON payout_transfer (user_id, created_at)
    WHERE status = 'SUCCESSFUL';

CREATE INDEX IF NOT EXISTS idx_allocation_entry_run_created_at
    ON allocation_entry (allocation_run_id, created_at);
