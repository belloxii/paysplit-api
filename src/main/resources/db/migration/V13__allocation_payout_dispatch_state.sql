ALTER TABLE allocation_entry
    ADD COLUMN transfer_id UUID REFERENCES payout_transfer(id),
    ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE UNIQUE INDEX idx_allocation_entry_transfer
    ON allocation_entry(transfer_id)
    WHERE transfer_id IS NOT NULL;
