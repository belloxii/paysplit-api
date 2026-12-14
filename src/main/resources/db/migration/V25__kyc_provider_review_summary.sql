ALTER TABLE kyc_session
    ADD COLUMN provider_status VARCHAR(40),
    ADD COLUMN provider_overall_status BOOLEAN,
    ADD COLUMN aml_status BOOLEAN,
    ADD COLUMN identity_checks_passed BOOLEAN,
    ADD COLUMN liveness_passed BOOLEAN;
