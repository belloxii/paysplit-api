ALTER TABLE virtual_account
    ADD COLUMN account_type VARCHAR(20) NOT NULL DEFAULT 'DYNAMIC';

ALTER TABLE virtual_account
    DROP CONSTRAINT IF EXISTS virtual_account_amount_minor_check;

ALTER TABLE virtual_account
    ADD CONSTRAINT chk_virtual_account_amount_minor_nonnegative
    CHECK (amount_minor >= 0);

CREATE UNIQUE INDEX uq_virtual_account_one_static_per_user
    ON virtual_account(user_id)
    WHERE account_type = 'STATIC';
