SET search_path = dennys;
DO $$
DECLARE
    league integer;
    cup integer;
    season integer;
    blue integer;
    red integer;
    final_series integer;
    upcoming integer;
    code integer;
    game integer;
BEGIN

INSERT INTO event_groups (name) VALUES ('Local League') RETURNING id INTO league;
INSERT INTO events (name, event_group_id, riot_tournament_id, status, start_date, end_date)
VALUES ('Opening Cup', league, 1001, 'COMPLETED', '2025-01-01 UTC', '2025-01-31 UTC')
RETURNING id INTO cup;
INSERT INTO events (name, event_group_id, riot_tournament_id, status, start_date, end_date)
VALUES ('Local Season', league, 1002, 'ACTIVE', '2025-02-01 UTC', '2099-12-31 UTC')
RETURNING id INTO season;

INSERT INTO teams (name) VALUES ('Blue Comets') RETURNING id INTO blue;
INSERT INTO teams (name) VALUES ('Red Giants') RETURNING id INTO red;
INSERT INTO team_events (team_id, event_id)
VALUES (blue, cup), (red, cup), (blue, season), (red, season);

WITH roster AS (
    INSERT INTO players (name)
    SELECT side || position FROM unnest(ARRAY['Blue','Red']) side
    CROSS JOIN unnest(ARRAY['Top','Jungle','Mid','Bot','Support']) position
    ORDER BY 1 RETURNING id, name
), accounts AS (
    INSERT INTO riot_accounts (player_id, riot_puuid, name, tag)
    SELECT id, rpad('local-' || name, 78, '_'), name, 'LOCAL' FROM roster
)
INSERT INTO players_to_team (player_id, team_id, event_id, joined_at)
SELECT r.id, te.team_id, te.event_id, e.start_date
FROM roster r
JOIN team_events te ON te.team_id = CASE WHEN r.name LIKE 'Blue%' THEN blue ELSE red END
JOIN events e ON e.id = te.event_id WHERE e.id IN (cup, season);

INSERT INTO series (event_id, total_games, status)
VALUES (cup, 1, 'COMPLETE') RETURNING id INTO final_series;
INSERT INTO series (event_id, total_games) VALUES (season, 3) RETURNING id INTO upcoming;
INSERT INTO team_to_series (team_id, series_id)
VALUES (blue, final_series), (red, final_series), (blue, upcoming), (red, upcoming);
INSERT INTO tournament_codes (shortcode, series_id, blue_team_id, red_team_id)
VALUES ('LOCAL-1001-1', final_series, blue, red) RETURNING id INTO code;
INSERT INTO games (series_id, number, tournament_code_id, riot_match_id)
VALUES (final_series, 1, code, 'NA1_1001') RETURNING id INTO game;
INSERT INTO game_results (game_id, winner_team_id, loser_team_id) VALUES (game, blue, red);
INSERT INTO series_results (series_id, winner_team_id, loser_team_id) VALUES (final_series, blue, red);

INSERT INTO riot_match_data (game_id, match)
SELECT game, jsonb_build_object('info', jsonb_build_object(
    'gameDuration', 1800,
    'teams', '[{"teamId":100,"win":true},{"teamId":200,"win":false}]'::jsonb,
    'participants', jsonb_agg(jsonb_build_object(
        'puuid', a.riot_puuid, 'riotIdGameName', a.name, 'riotIdTagline', a.tag,
        'teamId', CASE WHEN p.team_id = blue THEN 100 ELSE 200 END,
        'win', p.team_id = blue, 'kills', 3, 'deaths', 3, 'assists', 5
    ) ORDER BY a.name)
))
FROM players_to_team p JOIN riot_accounts a ON a.player_id = p.player_id
WHERE p.event_id = cup;
END $$;
