-- Operator-only bootstrap. Run manually in a trusted PostgreSQL console.
-- Replace the placeholder with the email of an already registered account.
-- Never expose this operation through a public API or run it as an application migration.

BEGIN;

DO $$
DECLARE
    target_email text := 'replace-with-registered-admin-email@example.com';
    updated_count integer;
BEGIN
    IF target_email = 'replace-with-registered-admin-email@example.com' THEN
        RAISE EXCEPTION 'Set target_email to the intended existing account before running this script.';
    END IF;

    UPDATE app_user
       SET role = 'ADMIN',
           updated_at = NOW()
     WHERE lower(email) = lower(target_email)
       AND email_verified = TRUE;

    GET DIAGNOSTICS updated_count = ROW_COUNT;
    IF updated_count <> 1 THEN
        RAISE EXCEPTION 'Expected exactly one registered account for %, updated % rows.', target_email, updated_count;
    END IF;
END $$;

SELECT id, email, role, email_verified
  FROM app_user
 WHERE role = 'ADMIN'
 ORDER BY updated_at DESC;

COMMIT;
