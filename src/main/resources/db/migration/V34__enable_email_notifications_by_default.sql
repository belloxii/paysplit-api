-- Enable email notifications for existing accounts as well as new ones.
ALTER TABLE notification_preference
    ALTER COLUMN email_enabled SET DEFAULT TRUE;

UPDATE notification_preference
SET email_enabled = TRUE,
    updated_at = CURRENT_TIMESTAMP
WHERE email_enabled = FALSE;
