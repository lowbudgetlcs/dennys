package models

import com.lowbudgetlcs.domain.event.models.Event
import com.lowbudgetlcs.domain.event.models.toEventDescription
import com.lowbudgetlcs.domain.event.models.toEventId
import com.lowbudgetlcs.domain.event.models.toEventName
import com.lowbudgetlcs.domain.event.models.toRiotTournamentId
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.event.models.types.EventStatus
import com.lowbudgetlcs.domain.history.models.HistoryEntry
import com.lowbudgetlcs.domain.history.models.PlayedGame
import com.lowbudgetlcs.domain.history.models.PlayedSeries
import com.lowbudgetlcs.domain.history.models.RosterMember
import com.lowbudgetlcs.domain.history.models.Stint
import com.lowbudgetlcs.domain.history.models.TeamSeason
import com.lowbudgetlcs.domain.history.models.entriesFor
import com.lowbudgetlcs.domain.history.models.newestFirst
import com.lowbudgetlcs.domain.history.models.withUnrosteredPlayers
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.player.models.types.PlayerName
import com.lowbudgetlcs.domain.series.game.models.Game
import com.lowbudgetlcs.domain.series.game.models.types.GameId
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.domain.team.models.types.TeamName
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import java.time.Instant

private val START = Instant.parse("2026-08-11T00:00:00Z")
private val PLAYER = RosterMember(PlayerId(1), PlayerName("ruuffian"))
private val OTHER = RosterMember(PlayerId(2), PlayerName("other"))

private fun day(n: Long): Instant = START.plusSeconds(n * 86_400)

private fun event(
    id: Int,
    start: Instant,
) = Event(
    id = id.toEventId(),
    name = "Event $id".toEventName(),
    description = "".toEventDescription(),
    eventGroupId = null,
    riotTournamentId = 1.toRiotTournamentId(),
    createdAt = start,
    startDate = start,
    endDate = start.plusSeconds(1),
    status = EventStatus.ACTIVE,
    eventStages = setOf(EventStage.REGULAR_SEASON),
)

/** A one-game series, played on [day]. */
private fun series(
    id: Int,
    day: Long,
    players: List<RosterMember>?,
) = PlayedSeries(
    Series(
        id = SeriesId(id),
        eventId = 10.toEventId(),
        eventStage = EventStage.REGULAR_SEASON,
        totalGames = 1,
        participants = TeamId(1) to TeamId(2),
        result = null,
        status = SeriesStatus.COMPLETE,
    ),
    listOf(PlayedGame(Game(GameId(id), SeriesId(id), null, null, 1, day(day), null), players)),
)

private fun season(
    roster: List<RosterMember>,
    vararg series: PlayedSeries,
) = TeamSeason(null, event(10, START), Team(TeamId(1), TeamName("Team 1"), null), roster, series.toList())

private fun HistoryEntry.seriesIds() = season.series.map { it.series.id.value }

class TeamSeasonTest :
    StringSpec({
        "match data decides which games a player is credited with" {
            val season =
                season(
                    listOf(PLAYER.copy(stint = Stint(day(0))), OTHER.copy(stint = Stint(day(0)))),
                    series(1, day = 1, players = listOf(PLAYER)),
                    series(2, day = 2, players = listOf(OTHER)),
                )
            season.entriesFor(PLAYER.id).single().seriesIds() shouldContainExactly listOf(1)
        }

        "without match data, the team's games during the stint count" {
            val season =
                season(
                    listOf(PLAYER.copy(stint = Stint(day(2), day(4)))),
                    series(1, day = 1, players = null),
                    series(2, day = 3, players = null),
                    series(3, day = 5, players = null),
                )
            season.entriesFor(PLAYER.id).single().seriesIds() shouldContainExactly listOf(2)
        }

        "each stint holds its own games" {
            val season =
                season(
                    listOf(
                        PLAYER.copy(stint = Stint(day(1), day(3))),
                        PLAYER.copy(stint = Stint(day(5))),
                    ),
                    series(1, day = 2, players = listOf(PLAYER)),
                    series(2, day = 6, players = listOf(PLAYER)),
                    series(3, day = 6, players = null),
                )
            season.entriesFor(PLAYER.id).map { it.stint?.startedAt to it.seriesIds() } shouldContainExactly
                listOf(day(1) to listOf(1), day(5) to listOf(2, 3))
        }

        "a game played before being added to the roster counts toward the first stint" {
            val season =
                season(listOf(PLAYER.copy(stint = Stint(day(2)))), series(1, day = 1, players = listOf(PLAYER)))
            season.entriesFor(PLAYER.id).single().seriesIds() shouldContainExactly listOf(1)
        }

        "a player who was never rostered has an entry without dates, for the games match data shows" {
            val season =
                season(
                    listOf(OTHER.copy(stint = Stint(day(0)))),
                    series(1, day = 1, players = listOf(PLAYER)),
                    series(2, day = 2, players = null),
                )
            val entry = season.entriesFor(PLAYER.id).single()
            entry.stint shouldBe null
            entry.seriesIds() shouldContainExactly listOf(1)
            entry.season.roster.map { it.id } shouldContainExactly listOf(OTHER.id, PLAYER.id)
        }

        "a rostered player who hasn't played still has an entry" {
            val season = season(listOf(PLAYER.copy(stint = Stint(day(0)))), series(1, day = 1, players = listOf(OTHER)))
            season
                .entriesFor(PLAYER.id)
                .single()
                .seriesIds()
                .shouldBeEmpty()
        }

        "an unrostered player is listed once, and a rostered one isn't repeated" {
            val rostered = OTHER.copy(stint = Stint(day(0)))
            val season =
                season(
                    listOf(rostered),
                    series(1, day = 1, players = listOf(PLAYER, OTHER)),
                    series(2, day = 2, players = listOf(PLAYER)),
                )
            season.withUnrosteredPlayers().roster shouldContainExactly listOf(rostered, PLAYER)
        }

        "history is ordered by newest event, then newest stint" {
            val old = HistoryEntry(season(emptyList()))
            val new = HistoryEntry(season(emptyList()).copy(event = event(9, day(30))))
            val firstStint = old.copy(stint = Stint(day(1)))
            val secondStint = old.copy(stint = Stint(day(2)))
            listOf(firstStint, new, old, secondStint).newestFirst() shouldContainExactly
                listOf(new, secondStint, firstStint, old)
        }
    })
