-- The journal (V35) was created before services posted to it. Bring it level with
-- wallet balances and in-flight transfers. Existing balances are not modified.
INSERT INTO ledger_account (id, account_code, name, account_type, currency, wallet_account_id, system_account)
VALUES
  (gen_random_uuid(), 'ASSET:FLUTTERWAVE_COLLECTION_CLEARING:NGN', 'Flutterwave collection clearing', 'ASSET', 'NGN', NULL, TRUE),
  (gen_random_uuid(), 'LIABILITY:FLUTTERWAVE_PAYOUTS_PAYABLE:NGN', 'Flutterwave payouts payable', 'LIABILITY', 'NGN', NULL, TRUE),
  (gen_random_uuid(), 'EQUITY:LEGACY_OPENING_BALANCE:NGN', 'Legacy wallet opening-balance conversion', 'EQUITY', 'NGN', NULL, TRUE)
ON CONFLICT (account_code, currency) DO NOTHING;

INSERT INTO ledger_account (id, account_code, name, account_type, currency, wallet_account_id, system_account)
SELECT gen_random_uuid(), 'WALLET:' || id::text, name || ' wallet', 'LIABILITY', currency, id, FALSE
FROM wallet_account
ON CONFLICT DO NOTHING;

WITH target AS (
    SELECT la.id AS account_id, wa.currency, wa.balance_minor AS expected
    FROM wallet_account wa JOIN ledger_account la ON la.wallet_account_id = wa.id
    UNION ALL
    SELECT la.id, la.currency,
           (SELECT COALESCE(SUM(amount_minor), 0) FROM payout_transfer
             WHERE status NOT IN ('SUCCESSFUL', 'FAILED') AND currency = la.currency)
    FROM ledger_account la WHERE la.account_code = 'LIABILITY:FLUTTERWAVE_PAYOUTS_PAYABLE:NGN'
), gap AS (
    SELECT t.account_id, t.currency,
           t.expected - COALESCE((
               SELECT SUM(CASE WHEN e.entry_side = 'CREDIT' THEN e.amount_minor ELSE -e.amount_minor END)
               FROM journal_entry e WHERE e.ledger_account_id = t.account_id), 0) AS amount
    FROM target t
), headers AS (
    INSERT INTO journal_transaction (id, idempotency_key, payload_fingerprint, reference_type,
        reference_id, currency, description, status, created_at)
    SELECT gen_random_uuid(), 'migration:catch-up:' || account_id::text,
           md5(account_id::text || ':' || amount::text), 'OPENING_BALANCE', account_id, currency,
           'Catch-up to wallet balance before live journal posting', 'DRAFT', CURRENT_TIMESTAMP
    FROM gap WHERE amount <> 0
    RETURNING id, reference_id
)
INSERT INTO journal_entry (id, journal_transaction_id, ledger_account_id, entry_side, amount_minor, currency)
SELECT gen_random_uuid(), h.id, g.account_id,
       CASE WHEN g.amount > 0 THEN 'CREDIT' ELSE 'DEBIT' END, ABS(g.amount), g.currency
FROM headers h JOIN gap g ON g.account_id = h.reference_id
UNION ALL
SELECT gen_random_uuid(), h.id, eq.id,
       CASE WHEN g.amount > 0 THEN 'DEBIT' ELSE 'CREDIT' END, ABS(g.amount), g.currency
FROM headers h JOIN gap g ON g.account_id = h.reference_id
JOIN ledger_account eq ON eq.account_code = 'EQUITY:LEGACY_OPENING_BALANCE:' || g.currency
                      AND eq.currency = g.currency;

UPDATE journal_transaction SET status = 'POSTED', posted_at = CURRENT_TIMESTAMP
WHERE reference_type = 'OPENING_BALANCE' AND status = 'DRAFT';
