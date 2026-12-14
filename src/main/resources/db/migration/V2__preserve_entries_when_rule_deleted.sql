ALTER TABLE allocation_entry
    DROP CONSTRAINT IF EXISTS allocation_entry_rule_id_fkey;

ALTER TABLE allocation_entry
    ADD CONSTRAINT fk_allocation_entry_rule
    FOREIGN KEY (rule_id)
    REFERENCES allocation_rule(id)
    ON DELETE SET NULL;
