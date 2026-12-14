-- Existing accounts predate mandatory signup verification. Preserve their access;
-- every account created after this migration remains unverified until its email link is used.
UPDATE app_user SET email_verified = TRUE WHERE email_verified = FALSE;
