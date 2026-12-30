START TRANSACTION;
SET search_path = dennys;

ALTER TABLE riot_accounts ADD COLUMN last_refreshed_at TIMESTAMPTZ;

COMMIT;
