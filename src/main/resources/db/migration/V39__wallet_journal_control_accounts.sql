-- Ensure every currency has the control accounts required by journal-backed
-- deposits, payout reservations/settlements, and legacy opening conversions.
-- Existing V35 accounts are preserved by the unique-key conflict handling.
INSERT INTO ledger_account (id, account_code, name, account_type, currency, wallet_account_id, system_account)
SELECT gen_random_uuid(), 'ASSET:FLUTTERWAVE_COLLECTION_CLEARING:' || currency,
       'Flutterwave collection clearing', 'ASSET', currency, NULL::uuid, TRUE
FROM (SELECT currency FROM wallet_account UNION SELECT 'NGN') currencies
UNION ALL
SELECT gen_random_uuid(), 'LIABILITY:FLUTTERWAVE_PAYOUTS_PAYABLE:' || currency,
       'Flutterwave payouts payable', 'LIABILITY', currency, NULL::uuid, TRUE
FROM (SELECT currency FROM wallet_account UNION SELECT 'NGN') currencies
UNION ALL
SELECT gen_random_uuid(), 'EQUITY:LEGACY_OPENING_BALANCE:' || currency,
       'Legacy wallet opening-balance conversion', 'EQUITY', currency, NULL::uuid, TRUE
FROM (SELECT currency FROM wallet_account UNION SELECT 'NGN') currencies
UNION ALL
SELECT gen_random_uuid(), 'ASSET:DEMO_DEPOSIT_CLEARING', 'Demo deposit clearing', 'ASSET',
       currency, NULL::uuid, TRUE
FROM (SELECT currency FROM wallet_account UNION SELECT 'NGN') currencies
UNION ALL
SELECT gen_random_uuid(), 'ASSET:FLUTTERWAVE_PAYOUT_CLEARING', 'Flutterwave payout clearing', 'ASSET',
       currency, NULL::uuid, TRUE
FROM (SELECT currency FROM wallet_account UNION SELECT 'NGN') currencies
ON CONFLICT (account_code, currency) DO NOTHING;
