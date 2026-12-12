-- Persist the administrator's manual KYC decision without retaining provider identity payloads.
ALTER TABLE kyc_session
    ADD COLUMN reviewed_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    ADD COLUMN reviewed_at TIMESTAMPTZ,
    ADD COLUMN review_reason VARCHAR(1000);

ALTER TABLE kyc_session
    ADD CONSTRAINT ck_kyc_session_review_metadata_complete CHECK (
        (reviewed_by IS NULL AND reviewed_at IS NULL AND review_reason IS NULL)
        OR (reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL AND review_reason IS NOT NULL)
    );

CREATE INDEX idx_kyc_session_needs_review_created_at
    ON kyc_session (created_at ASC)
    WHERE status = 'NEEDS_REVIEW';
