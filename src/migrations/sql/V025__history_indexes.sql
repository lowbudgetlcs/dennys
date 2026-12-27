START TRANSACTION;
SET search_path = dennys;

-- Lookups that no primary key or unique constraint already covers.
CREATE INDEX team_events_event_id_idx ON team_events (event_id);
CREATE INDEX players_to_team_event_team_idx ON players_to_team (event_id, team_id);
CREATE INDEX players_to_team_player_id_idx ON players_to_team (player_id);
CREATE INDEX team_to_series_series_id_idx ON team_to_series (series_id);
CREATE INDEX tournament_codes_series_id_idx ON tournament_codes (series_id);
CREATE INDEX riot_accounts_player_id_idx ON riot_accounts (player_id);

-- Finds a player's games by puuid without parsing every stored match.
CREATE INDEX riot_match_data_participants_idx
  ON riot_match_data USING GIN ((match->'metadata'->'participants') jsonb_path_ops);

COMMIT;
