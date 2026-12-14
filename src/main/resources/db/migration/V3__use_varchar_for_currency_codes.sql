ALTER TABLE allocation_rule
    ALTER COLUMN currency TYPE VARCHAR(3);

ALTER TABLE deposit
    ALTER COLUMN currency TYPE VARCHAR(3);

ALTER TABLE allocation_entry
    ALTER COLUMN currency TYPE VARCHAR(3);
