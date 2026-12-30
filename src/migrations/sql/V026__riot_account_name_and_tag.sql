START TRANSACTION;
SET search_path = dennys;

ALTER TABLE riot_accounts
    ADD COLUMN name TEXT,
    ADD COLUMN tag TEXT;

COMMIT;
