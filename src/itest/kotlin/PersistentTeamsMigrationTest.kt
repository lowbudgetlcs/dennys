import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.StringSpec
import io.kotest.extensions.testcontainers.JdbcDatabaseContainerSpecExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.testcontainers.postgresql.PostgreSQLContainer
import java.io.File

private val migrations =
    File(PersistentTeamsMigrationTest::class.java.getResource("/sql")!!.toURI()).listFiles()!!.sortedBy { it.name }

class PersistentTeamsMigrationTest :
    StringSpec({
        val ds =
            install(JdbcDatabaseContainerSpecExtension(PostgreSQLContainer("postgres:15-alpine"))) {
                maximumPoolSize = 1
            }
        val dsl = DSL.using(ds, SQLDialect.POSTGRES)

        fun run(sql: String) = ds.connection.use { it.createStatement().execute(sql) }

        fun rows(sql: String) = dsl.fetch(sql).map { it.intoList().joinToString("|") }

        beforeSpec {
            migrations.takeWhile { it.name < "V024" }.forEach { run(it.readText()) }
            run(
                """
                SET search_path = dennys;
                INSERT INTO event_groups (id, name) VALUES (1, 'S15'), (2, 'S16'), (3, 'S17');
                INSERT INTO events (id, name, riot_tournament_id, start_date, end_date, event_group_id, status) VALUES
                  (1, 'S15 Audit', 1, '2025-08-25Z', '2025-11-30Z', 1, 'COMPLETED'),
                  (2, 'S16 Tax Haven', 2, '2026-01-05Z', '2026-05-31Z', 2, 'COMPLETED'),
                  (3, 'S17 Financial', 3, '2026-08-11Z', '2026-12-25Z', 3, 'ACTIVE');
                INSERT INTO teams (id, name, logo, event_id) VALUES
                  (1, 'Tree Gang', 'real.png', 1),
                  (2, 'Tree Gang', 'ggs.png', NULL),
                  (3, 'Tree Gang', '', 2),
                  (4, 'Tree Gang', NULL, 3),
                  (5, 'Zafa and Pals', 'old.png', NULL),
                  (6, 'Zafa And Pals', 'new.png', 3),
                  (7, 'Newcomers', NULL, 3),
                  (8, 'Omega Gaming', NULL, NULL);
                INSERT INTO series (id, event_id, total_games, stage) VALUES
                  (1, 1, 3, 'REGULAR_SEASON'), (2, 3, 3, 'REGULAR_SEASON'), (3, 2, 3, 'REGULAR_SEASON');
                -- Series 3 is filed under an event that team 7 never entered.
                INSERT INTO team_to_series (team_id, series_id) VALUES (1, 1), (5, 1), (4, 2), (6, 2), (3, 3), (7, 3);
                INSERT INTO tournament_codes (id, shortcode, blue_team_id, red_team_id, series_id) VALUES
                  (1, 'S15', 5, 1, 1), (2, 'S17', 4, 6, 2);
                INSERT INTO games (id, number, series_id) VALUES (1, 1, 2);
                INSERT INTO game_results (game_id, winner_team_id, loser_team_id) VALUES (1, 4, 6);
                INSERT INTO series_results (series_id, winner_team_id, loser_team_id) VALUES (2, 6, 4);
                INSERT INTO players (id, name) VALUES (1, 'one'), (2, 'two');
                INSERT INTO players_to_team (player_id, team_id) VALUES (1, 4), (2, 6);
                """.trimIndent(),
            )
            migrations.dropWhile { it.name < "V024" }.forEach { run(it.readText()) }
            run("SET search_path = dennys")
        }

        "copies collapse onto the lowest id with the newest name and newest real logo, and unused teams go" {
            rows("SELECT id, name, logo FROM teams ORDER BY id") shouldContainExactly
                listOf("1|Tree Gang|real.png", "5|Zafa And Pals|new.png", "7|Newcomers|null")
        }

        "a merged team is in every event it played, but a misfiled series adds no entry" {
            rows("SELECT team_id, event_id FROM team_events ORDER BY 1, 2") shouldContainExactly
                listOf("1|1", "1|2", "1|3", "5|1", "5|3", "7|3")
        }

        "series, codes and results follow the merged team" {
            rows("SELECT series_id, team_id FROM team_to_series ORDER BY 1, 2") shouldContainExactly
                listOf("1|1", "1|5", "2|1", "2|5", "3|1", "3|7")
            rows("SELECT id, blue_team_id, red_team_id FROM tournament_codes ORDER BY id") shouldContainExactly
                listOf("1|5|1", "2|1|5")
            rows("SELECT winner_team_id, loser_team_id FROM game_results") shouldContainExactly listOf("1|5")
            rows("SELECT winner_team_id, loser_team_id FROM series_results") shouldContainExactly listOf("5|1")
        }

        "roster entries belong to their event and start with it" {
            rows(
                """
                SELECT player_id, team_id, event_id, joined_at = '2026-08-11Z', left_at
                FROM players_to_team ORDER BY player_id
                """.trimIndent(),
            ) shouldContainExactly listOf("1|1|3|true|null", "2|5|3|true|null")
        }

        "a player has one active roster entry per event, and any number of past ones" {
            run("INSERT INTO players_to_team (player_id, team_id, event_id, left_at) VALUES (1, 5, 3, now())")
            shouldThrow<java.sql.SQLException> {
                run("INSERT INTO players_to_team (player_id, team_id, event_id) VALUES (1, 5, 3)")
            }
            dsl.fetchCount(DSL.table("players_to_team"), DSL.condition("player_id = 1")) shouldBe 2
        }
    })
