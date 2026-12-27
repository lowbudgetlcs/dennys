START TRANSACTION;
SET search_path = dennys;

-- Sessions are keyed by sha256(token), so the raw cookie value never reaches the database.
-- Existing rows can't be re-keyed: everyone signs in again.
DROP TABLE sessions;

CREATE TABLE sessions (
  token_hash TEXT PRIMARY KEY,
  user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX sessions_user_id_idx ON sessions (user_id);

COMMIT;
