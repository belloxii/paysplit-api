-- Remove AML-only state and the demo enforcement setting.
-- Historical migrations remain immutable; this forward migration cleans existing databases.
ALTER TABLE kyc_session
    DROP CONSTRAINT IF EXISTS ck_kyc_session_aml_review_metadata,
    DROP COLUMN IF EXISTS aml_cleared_after_review,
    DROP COLUMN IF EXISTS aml_reviewed_by,
    DROP COLUMN IF EXISTS aml_reviewed_at,
    DROP COLUMN IF EXISTS aml_review_reason,
    DROP COLUMN IF EXISTS aml_status;

DROP TABLE IF EXISTS app_system_setting;
