ALTER TABLE app_user
    ADD COLUMN role VARCHAR(20) NOT NULL DEFAULT 'USER';

ALTER TABLE app_user
    ADD CONSTRAINT chk_app_user_role CHECK (role IN ('USER', 'ADMIN'));

CREATE INDEX idx_app_user_role_created ON app_user(role, created_at DESC);
