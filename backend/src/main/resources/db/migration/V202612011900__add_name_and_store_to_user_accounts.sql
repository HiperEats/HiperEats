-- Accounts created by an admin (HE-35) have the person's name and, for couriers and technicians,
-- the store they work at. The accounts created before have neither, so both columns allow NULL;
-- the application checks which roles need a store.
ALTER TABLE user_accounts
    ADD COLUMN name     TEXT,
    ADD COLUMN store_id BIGINT REFERENCES stores (id);

CREATE INDEX user_accounts_store_id_idx ON user_accounts (store_id);
