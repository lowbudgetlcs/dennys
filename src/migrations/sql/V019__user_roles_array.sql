START TRANSACTION;
SET search_path = dennys;

-- Legacy roles were joined with ',' or ':'. 'admin' becomes ADMIN, and every other user an ORGANIZER.
ALTER TABLE users
  ALTER COLUMN roles TYPE TEXT[] USING (
    CASE WHEN 'admin' = ANY (regexp_split_to_array(roles, '[,:]')) THEN ARRAY['ADMIN'] ELSE ARRAY['ORGANIZER'] END
  ),
  ADD CONSTRAINT users_roles_known CHECK (roles <@ ARRAY['ADMIN', 'ORGANIZER']);

-- The service account that owned the legacy tokens; App keys replace it.
UPDATE users SET is_active = false WHERE username = 'default_user';

COMMIT;
