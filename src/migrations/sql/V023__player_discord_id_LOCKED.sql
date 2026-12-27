START TRANSACTION;
SET search_path = dennys;

ALTER TABLE players ADD COLUMN discord_id BIGINT UNIQUE;

COMMIT;
