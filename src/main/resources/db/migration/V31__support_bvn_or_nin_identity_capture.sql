ALTER TABLE kyc_session
    ADD COLUMN encrypted_identity_number TEXT,
    ADD COLUMN captured_identity_type VARCHAR(3),
    ADD COLUMN identity_consent BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN identity_provisioned BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN identity_matches_dojah BOOLEAN;

UPDATE kyc_session
SET encrypted_identity_number = encrypted_nin,
    captured_identity_type = 'NIN',
    identity_consent = nin_consent,
    identity_provisioned = nin_provisioned,
    identity_matches_dojah = nin_matches_dojah
WHERE encrypted_nin IS NOT NULL OR nin_provisioned = TRUE;
