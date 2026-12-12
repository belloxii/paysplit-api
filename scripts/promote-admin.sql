-- Operator-only bootstrap. Run manually in a trusted PostgreSQL console.
-- Replace the placeholder with the email of an already registered account.
-- Never expose this operation through a public API or run it as an application migration.

BEGIN;

DO $$
DECLARE
    target_email text := 'replace-with-registered-admin-email@example.com';
BEGIN
    IF target_email = 'replace-with-registered-admin-email@example.com' THEN
        RAISE EXCEPTION 'Set target_email to the intended existing account before running this script.';
    END IF;

    UPDATE app_user
       SET role = 'ADMIN',
           updated_at = NOW()
     WHERE lower(email) = lower(target_email);

    IF NOT FOUND THEN
        RAISE EXCEPTION 'No registered PaySplit account found for %.', target_email;
    END IF;
END $$;

SELECT id, email, role, email_verified
  FROM app_user
 WHERE role = 'ADMIN'
 ORDER BY updated_at DESC;

COMMIT;
