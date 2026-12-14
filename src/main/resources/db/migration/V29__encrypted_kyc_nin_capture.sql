ALTER TABLE kyc_session
    ADD COLUMN encrypted_nin TEXT,
    ADD COLUMN nin_consent BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN nin_matches_dojah BOOLEAN;
