ALTER TABLE app_user
    ADD COLUMN phone VARCHAR(30),
    ADD COLUMN country_code VARCHAR(2) NOT NULL DEFAULT 'NG',
    ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'NGN',
    ADD COLUMN employer_name VARCHAR(160),
    ADD COLUMN password_changed_at TIMESTAMPTZ;

CREATE TABLE notification_preference (
    user_id UUID PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    in_app_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    email_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    sms_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO notification_preference(user_id)
SELECT id FROM app_user;
