-- Existing rows remain nullable so historical duplicate provider data can be audited
-- without making this migration destructive. New static accounts receive a unique
-- bank/account fingerprint and cannot be assigned to more than one PaySplit user.
ALTER TABLE virtual_account
    ADD COLUMN static_account_fingerprint VARCHAR(180);

CREATE UNIQUE INDEX uq_virtual_account_static_fingerprint
    ON virtual_account(static_account_fingerprint)
    WHERE static_account_fingerprint IS NOT NULL;
