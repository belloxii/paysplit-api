ALTER TABLE beneficiary ADD COLUMN narration VARCHAR(180);
ALTER TABLE beneficiary ADD COLUMN archived BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_beneficiary_user_active_created
    ON beneficiary (user_id, created_at DESC)
    WHERE archived = FALSE;
