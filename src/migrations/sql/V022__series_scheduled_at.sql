START TRANSACTION;
SET search_path = dennys;

ALTER TABLE series ADD COLUMN scheduled_at TIMESTAMPTZ;

CREATE INDEX series_scheduled_at_idx ON series (scheduled_at) WHERE scheduled_at IS NOT NULL;

COMMIT;
