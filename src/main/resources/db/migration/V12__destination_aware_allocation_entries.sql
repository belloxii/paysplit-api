ALTER TABLE allocation_entry
    ADD COLUMN destination_type VARCHAR(30) NOT NULL DEFAULT 'LABEL',
    ADD COLUMN destination_reference VARCHAR(160);

CREATE INDEX idx_allocation_entry_destination_status
    ON allocation_entry(destination_type, status, created_at);
