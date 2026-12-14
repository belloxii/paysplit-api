ALTER TABLE kyc_session
    ADD COLUMN aml_cleared_after_review BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN aml_reviewed_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    ADD COLUMN aml_reviewed_at TIMESTAMPTZ,
    ADD COLUMN aml_review_reason VARCHAR(1000);

ALTER TABLE kyc_session
    ADD CONSTRAINT ck_kyc_session_aml_review_metadata CHECK (
        (aml_cleared_after_review = FALSE AND aml_reviewed_by IS NULL
            AND aml_reviewed_at IS NULL AND aml_review_reason IS NULL)
        OR (aml_cleared_after_review = TRUE AND aml_reviewed_by IS NOT NULL
            AND aml_reviewed_at IS NOT NULL AND aml_review_reason IS NOT NULL)
    );
