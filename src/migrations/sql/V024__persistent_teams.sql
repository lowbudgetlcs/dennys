START TRANSACTION;
SET search_path = dennys;

-- Teams used to be one row per event. They become one row per real team, entered into events through team_events.
CREATE TABLE team_events (
  team_id INTEGER NOT NULL REFERENCES teams(id),
  event_id INTEGER NOT NULL REFERENCES events(id),
  PRIMARY KEY (team_id, event_id)
);

ALTER TABLE teams DROP CONSTRAINT teams_name_event_id_key;

-- The same team, spelled differently across seasons. Staff confirmed each pair.
UPDATE teams t SET name = r.new_name
FROM (VALUES
  ('A Couple of Quackers', 'A couple of quackers'),
  ('Big Farma', 'BigFarma'),
  (E'Cr\uFFFDme Liqu\uFFFDur', 'Crème Liquéur'),
  ('DD4T Pepper', 'DD4T: Pepper'),
  ('GoatMilk Lifestyle', 'Goatmilk Lifestyle'),
  ('Hunter’s Association', 'Hunter''s Association'),
  ('Naughty Bois???', 'Naughty Bois'),
  ('OML Elderly Zoomers', 'OML: Elderly Zoomers'),
  ('Rice to the bottom', 'Rice to the Bottom'),
  ('What The Bread', 'What the Bread'),
  ('Win or Learn', 'Win Or Learn'),
  ('Zafa and Pals', 'Zafa And Pals')
) AS r (old_name, new_name)
WHERE t.name = r.old_name;

CREATE TEMP TABLE team_merge ON COMMIT DROP AS
SELECT id, min(id) OVER (PARTITION BY name) AS kept_id FROM teams;

INSERT INTO team_events (team_id, event_id)
SELECT DISTINCT m.kept_id, t.event_id
FROM teams t JOIN team_merge m USING (id)
WHERE t.event_id IS NOT NULL
UNION
-- Only for teams with no event of their own: a series filed under another event is a mistake, not an entry.
SELECT DISTINCT m.kept_id, s.event_id
FROM teams t
JOIN team_merge m USING (id)
JOIN team_to_series ts ON ts.team_id = t.id
JOIN series s ON s.id = ts.series_id
WHERE t.event_id IS NULL;

ALTER TABLE players_to_team
  ADD COLUMN event_id INTEGER,
  ADD COLUMN joined_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  ADD COLUMN left_at TIMESTAMPTZ;

UPDATE players_to_team p SET event_id = e.id, joined_at = e.start_date
FROM teams t JOIN events e ON e.id = t.event_id
WHERE t.id = p.team_id;

-- The newest real logo wins. 'ggs.png' is a placeholder shared by dozens of teams.
UPDATE teams t SET logo = l.logo
FROM (
  SELECT DISTINCT ON (m.kept_id) m.kept_id, o.logo
  FROM teams o JOIN team_merge m USING (id)
  WHERE o.logo NOT IN ('', 'ggs.png')
  ORDER BY m.kept_id, o.id DESC
) l
WHERE t.id = l.kept_id;

UPDATE players_to_team x SET team_id = m.kept_id FROM team_merge m WHERE x.team_id = m.id AND m.id <> m.kept_id;
UPDATE team_to_series x SET team_id = m.kept_id FROM team_merge m WHERE x.team_id = m.id AND m.id <> m.kept_id;
UPDATE tournament_codes x SET blue_team_id = m.kept_id
  FROM team_merge m WHERE x.blue_team_id = m.id AND m.id <> m.kept_id;
UPDATE tournament_codes x SET red_team_id = m.kept_id
  FROM team_merge m WHERE x.red_team_id = m.id AND m.id <> m.kept_id;
UPDATE game_results x SET winner_team_id = m.kept_id
  FROM team_merge m WHERE x.winner_team_id = m.id AND m.id <> m.kept_id;
UPDATE game_results x SET loser_team_id = m.kept_id
  FROM team_merge m WHERE x.loser_team_id = m.id AND m.id <> m.kept_id;
UPDATE series_results x SET winner_team_id = m.kept_id
  FROM team_merge m WHERE x.winner_team_id = m.id AND m.id <> m.kept_id;
UPDATE series_results x SET loser_team_id = m.kept_id
  FROM team_merge m WHERE x.loser_team_id = m.id AND m.id <> m.kept_id;

DELETE FROM teams t USING team_merge m WHERE t.id = m.id AND m.id <> m.kept_id;
DELETE FROM teams t WHERE NOT EXISTS (SELECT 1 FROM team_events te WHERE te.team_id = t.id);

ALTER TABLE players_to_team
  DROP CONSTRAINT players_to_team_unique,
  DROP CONSTRAINT players_to_team_team_fkey,
  ALTER COLUMN event_id SET NOT NULL,
  ADD CONSTRAINT players_to_team_team_event_fkey
    FOREIGN KEY (team_id, event_id) REFERENCES team_events (team_id, event_id) ON DELETE CASCADE;

CREATE UNIQUE INDEX players_to_team_active_key ON players_to_team (player_id, event_id) WHERE left_at IS NULL;

ALTER TABLE teams DROP COLUMN event_id;
CREATE UNIQUE INDEX teams_name_key ON teams (lower(name));

DROP TABLE players_to_event;

COMMIT;
