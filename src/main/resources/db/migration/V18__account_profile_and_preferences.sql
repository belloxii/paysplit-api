ALTER TABLE app_user
    ADD COLUMN phone VARCHAR(30),
    ADD COLUMN country_code VARCHAR(2) NOT NULL DEFAULT 'NG',
    ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'NGN',
    ADD COLUMN employer_name VARCHAR(160),
    ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT TRUE,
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

CREATE TABLE auth_action_token (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    purpose VARCHAR(30) NOT NULL CHECK (purpose IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET')),
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_auth_action_token_user_purpose
    ON auth_action_token(user_id, purpose, expires_at DESC);
