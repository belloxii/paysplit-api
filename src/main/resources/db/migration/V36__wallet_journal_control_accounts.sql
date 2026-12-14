-- System control accounts required for journal-backed deposits and payout settlement.
-- The legacy opening-balance conversion in V35 remains the only opening import.
INSERT INTO ledger_account (id, account_code, name, account_type, currency, wallet_account_id, system_account)
SELECT gen_random_uuid(), 'ASSET:DEMO_DEPOSIT_CLEARING', 'Demo deposit clearing', 'ASSET',
       currency, NULL::uuid, TRUE
FROM (SELECT currency FROM wallet_account UNION SELECT 'NGN') currencies
UNION ALL
SELECT gen_random_uuid(), 'ASSET:FLUTTERWAVE_PAYOUT_CLEARING', 'Flutterwave payout clearing', 'ASSET',
       currency, NULL::uuid, TRUE
FROM (SELECT currency FROM wallet_account UNION SELECT 'NGN') currencies
ON CONFLICT (account_code, currency) DO NOTHING;
