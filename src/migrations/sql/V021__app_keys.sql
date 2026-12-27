START TRANSACTION;
SET search_path = dennys;

-- App keys replace access tokens. Old tokens are dropped, not migrated: their holders get a new key.
DROP TABLE access_tokens;

CREATE TABLE app_keys (
  id INTEGER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  key_hash TEXT NOT NULL UNIQUE,
  name TEXT NOT NULL,
  -- A contact for the App: its owner has no account.
  owner TEXT NOT NULL,
  scopes TEXT[] NOT NULL CHECK (NOT 'admin' = ANY (scopes)),
  rate_limit_per_min INTEGER NOT NULL DEFAULT 60 CHECK (rate_limit_per_min > 0),
  first_party BOOLEAN NOT NULL DEFAULT false,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  expires_at TIMESTAMPTZ,
  revoked_at TIMESTAMPTZ,
  -- The Admin who issued the key.
  user_id INTEGER NOT NULL REFERENCES users(id)
);

COMMIT;
