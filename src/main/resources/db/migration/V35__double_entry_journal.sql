-- Expand-only double-entry journal foundation. Existing wallet balances remain untouched.
CREATE TABLE ledger_account (
    id UUID PRIMARY KEY,
    account_code VARCHAR(100) NOT NULL,
    name VARCHAR(160) NOT NULL,
    account_type VARCHAR(20) NOT NULL CHECK (account_type IN ('ASSET','LIABILITY','EQUITY','REVENUE','EXPENSE')),
    currency VARCHAR(3) NOT NULL,
    wallet_account_id UUID UNIQUE REFERENCES wallet_account(id),
    system_account BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_ledger_account_code_currency UNIQUE (account_code, currency)
);

CREATE TABLE journal_transaction (
    id UUID PRIMARY KEY,
    idempotency_key VARCHAR(180) NOT NULL UNIQUE,
    payload_fingerprint VARCHAR(128) NOT NULL,
    reference_type VARCHAR(40) NOT NULL,
    reference_id UUID,
    currency VARCHAR(3) NOT NULL,
    description VARCHAR(240) NOT NULL,
    status VARCHAR(12) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','POSTED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    posted_at TIMESTAMPTZ
);

CREATE TABLE journal_entry (
    id UUID PRIMARY KEY,
    journal_transaction_id UUID NOT NULL REFERENCES journal_transaction(id),
    ledger_account_id UUID NOT NULL REFERENCES ledger_account(id),
    entry_side VARCHAR(6) NOT NULL CHECK (entry_side IN ('DEBIT','CREDIT')),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    currency VARCHAR(3) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_journal_entry_transaction ON journal_entry(journal_transaction_id);
CREATE INDEX idx_journal_entry_account_created ON journal_entry(ledger_account_id, created_at DESC);
CREATE INDEX idx_journal_transaction_reference ON journal_transaction(reference_type, reference_id);

-- One ledger sub-account for every existing wallet. This is an additive mapping.
INSERT INTO ledger_account (id, account_code, name, account_type, currency, wallet_account_id, system_account)
SELECT gen_random_uuid(), 'WALLET:' || id::text, name || ' wallet', 'LIABILITY',
       currency, id, FALSE
FROM wallet_account
ON CONFLICT (account_code, currency) DO NOTHING;

-- System control accounts. Seed one currency-specific control account for every
-- currency already present in wallet_account; NGN is the currently supported wallet currency.
INSERT INTO ledger_account (id, account_code, name, account_type, currency, wallet_account_id, system_account)
SELECT gen_random_uuid(), 'ASSET:FLUTTERWAVE_COLLECTION_CLEARING:' || currency,
       'Flutterwave collection clearing', 'ASSET', currency, NULL::uuid, TRUE
FROM (SELECT DISTINCT currency FROM wallet_account) currencies
UNION ALL
SELECT gen_random_uuid(), 'LIABILITY:FLUTTERWAVE_PAYOUTS_PAYABLE:' || currency,
       'Flutterwave payouts payable', 'LIABILITY', currency, NULL::uuid, TRUE
FROM (SELECT DISTINCT currency FROM wallet_account) currencies
UNION ALL
SELECT gen_random_uuid(), 'EQUITY:LEGACY_OPENING_BALANCE:' || currency,
       'Legacy wallet opening-balance conversion', 'EQUITY', currency, NULL::uuid, TRUE
FROM (SELECT DISTINCT currency FROM wallet_account) currencies
ON CONFLICT (account_code, currency) DO NOTHING;

-- Convert each existing positive customer wallet balance into a balanced opening journal.
-- The original wallet_account.balance_minor and wallet_ledger_entry rows are not modified.
WITH opening AS (
    SELECT wa.id AS wallet_id, wa.user_id, wa.balance_minor, wa.currency,
           la.id AS wallet_ledger_account_id,
           ea.id AS equity_account_id
    FROM wallet_account wa
    JOIN ledger_account la ON la.wallet_account_id = wa.id
    JOIN ledger_account ea ON ea.account_code = 'EQUITY:LEGACY_OPENING_BALANCE:' || wa.currency
                           AND ea.currency = wa.currency
    WHERE wa.balance_minor > 0
), headers AS (
    INSERT INTO journal_transaction (
        id, idempotency_key, payload_fingerprint, reference_type, reference_id,
        currency, description, status, created_at, posted_at
    )
    SELECT gen_random_uuid(), 'migration:opening-wallet:' || wallet_id::text,
           md5(wallet_id::text || ':' || balance_minor::text || ':' || currency),
           'OPENING_BALANCE', wallet_id, currency,
           'Opening balance imported from legacy wallet balance', 'DRAFT',
           CURRENT_TIMESTAMP, NULL
    FROM opening
    RETURNING id, reference_id
)
INSERT INTO journal_entry (id, journal_transaction_id, ledger_account_id, entry_side, amount_minor, currency)
SELECT gen_random_uuid(), h.id, o.equity_account_id, 'DEBIT', o.balance_minor, o.currency
FROM headers h JOIN opening o ON o.wallet_id = h.reference_id
UNION ALL
SELECT gen_random_uuid(), h.id, o.wallet_ledger_account_id, 'CREDIT', o.balance_minor, o.currency
FROM headers h JOIN opening o ON o.wallet_id = h.reference_id;

-- Mark the opening journals posted only after both sides have been inserted.
UPDATE journal_transaction
SET status = 'POSTED', posted_at = CURRENT_TIMESTAMP
WHERE reference_type = 'OPENING_BALANCE' AND status = 'DRAFT';

-- Enforce balance and currency at commit time. Deferred validation allows the posting
-- transaction to insert the header, insert all lines, and mark the journal POSTED atomically.
CREATE OR REPLACE FUNCTION paysplit_assert_journal_balanced(p_journal_id UUID)
RETURNS VOID LANGUAGE plpgsql AS $$
DECLARE
    v_status VARCHAR(12);
    v_currency VARCHAR(3);
    v_count BIGINT;
    v_debits NUMERIC(30,0);
    v_credits NUMERIC(30,0);
    v_bad_currency BIGINT;
BEGIN
    SELECT status, currency INTO v_status, v_currency
    FROM journal_transaction WHERE id = p_journal_id;
    IF NOT FOUND OR v_status <> 'POSTED' THEN RETURN; END IF;

    SELECT COUNT(*),
           COALESCE(SUM(amount_minor) FILTER (WHERE entry_side = 'DEBIT'), 0),
           COALESCE(SUM(amount_minor) FILTER (WHERE entry_side = 'CREDIT'), 0),
           COUNT(*) FILTER (WHERE currency <> v_currency)
    INTO v_count, v_debits, v_credits, v_bad_currency
    FROM journal_entry WHERE journal_transaction_id = p_journal_id;

    IF v_count < 2 OR v_debits <> v_credits OR v_bad_currency <> 0 THEN
        RAISE EXCEPTION 'Journal % is not balanced (entries %, debits %, credits %, currency mismatches %)',
            p_journal_id, v_count, v_debits, v_credits, v_bad_currency
            USING ERRCODE = '23514';
    END IF;
END;
$$;

CREATE OR REPLACE FUNCTION paysplit_check_journal_constraint()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_journal_id UUID;
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF TG_TABLE_NAME = 'journal_transaction' THEN
            v_journal_id := OLD.id;
        ELSE
            v_journal_id := OLD.journal_transaction_id;
        END IF;
    ELSE
        IF TG_TABLE_NAME = 'journal_transaction' THEN
            v_journal_id := NEW.id;
        ELSE
            v_journal_id := NEW.journal_transaction_id;
        END IF;
    END IF;
    PERFORM paysplit_assert_journal_balanced(v_journal_id);
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER ck_journal_transaction_balanced
AFTER INSERT OR UPDATE ON journal_transaction
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION paysplit_check_journal_constraint();

CREATE CONSTRAINT TRIGGER ck_journal_entries_balanced
AFTER INSERT OR UPDATE OR DELETE ON journal_entry
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION paysplit_check_journal_constraint();

-- Posted journals are immutable. Drafts may only exist inside the transaction that posts them.
CREATE OR REPLACE FUNCTION paysplit_protect_posted_journal()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_journal_id UUID;
    v_status VARCHAR(12);
BEGIN
    IF TG_TABLE_NAME = 'journal_transaction' THEN
        IF TG_OP <> 'INSERT' AND OLD.status = 'POSTED' THEN
            RAISE EXCEPTION 'Posted journal transactions are immutable' USING ERRCODE = '55000';
        END IF;
    ELSE
        IF TG_OP = 'DELETE' THEN
            v_journal_id := OLD.journal_transaction_id;
        ELSE
            v_journal_id := NEW.journal_transaction_id;
        END IF;
        SELECT status INTO v_status FROM journal_transaction WHERE id = v_journal_id;
        IF v_status = 'POSTED' THEN
            RAISE EXCEPTION 'Entries in posted journals are immutable' USING ERRCODE = '55000';
        END IF;
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_protect_posted_journal
BEFORE UPDATE OR DELETE ON journal_transaction
FOR EACH ROW EXECUTE FUNCTION paysplit_protect_posted_journal();

CREATE TRIGGER trg_protect_posted_journal_entry
BEFORE INSERT OR UPDATE OR DELETE ON journal_entry
FOR EACH ROW EXECUTE FUNCTION paysplit_protect_posted_journal();

-- Wallet account rows are mapped once; balances remain the legacy projection until a later cutover.
