-- Assign every user a stable, human-friendly sequential account ID.
CREATE SEQUENCE app_user_account_id_seq START WITH 1 INCREMENT BY 1;

ALTER TABLE app_user ADD COLUMN account_id VARCHAR(20);

WITH numbered_users AS (
    SELECT id, ROW_NUMBER() OVER (ORDER BY created_at ASC, id ASC) AS account_number
    FROM app_user
)
UPDATE app_user AS users
SET account_id = 'PS' || LPAD(numbered_users.account_number::TEXT, 5, '0')
FROM numbered_users
WHERE users.id = numbered_users.id;

SELECT setval(
    'app_user_account_id_seq',
    GREATEST(COALESCE((SELECT COUNT(*) FROM app_user), 0), 1),
    EXISTS (SELECT 1 FROM app_user)
);

ALTER TABLE app_user
    ALTER COLUMN account_id SET NOT NULL,
    ALTER COLUMN account_id SET DEFAULT ('PS' || LPAD(nextval('app_user_account_id_seq')::TEXT, 5, '0'));

ALTER TABLE app_user ADD CONSTRAINT uq_app_user_account_id UNIQUE (account_id);
