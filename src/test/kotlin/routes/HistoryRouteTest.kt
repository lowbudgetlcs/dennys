package routes

import com.lowbudgetlcs.api.routes.v1.player.playerRoutesV1
import com.lowbudgetlcs.api.routes.v1.team.teamRoutesV1
import com.lowbudgetlcs.api.setupStatusPages
import com.lowbudgetlcs.domain.event.models.Event
import com.lowbudgetlcs.domain.event.models.toEventDescription
import com.lowbudgetlcs.domain.event.models.toEventId
import com.lowbudgetlcs.domain.event.models.toEventName
import com.lowbudgetlcs.domain.event.models.toRiotTournamentId
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.event.models.types.EventStatus
import com.lowbudgetlcs.domain.history.IHistoryService
import com.lowbudgetlcs.domain.history.models.CaptainStint
import com.lowbudgetlcs.domain.history.models.HistoryEntry
import com.lowbudgetlcs.domain.history.models.PlayedGame
import com.lowbudgetlcs.domain.history.models.PlayedSeries
import com.lowbudgetlcs.domain.history.models.RosterMember
import com.lowbudgetlcs.domain.history.models.TeamSeason
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.player.models.types.PlayerName
import com.lowbudgetlcs.domain.series.game.models.Game
import com.lowbudgetlcs.domain.series.game.models.GameResult
import com.lowbudgetlcs.domain.series.game.models.types.GameId
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.series.models.SeriesResult
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.domain.team.models.types.TeamName
import com.lowbudgetlcs.serializers.InstantSerializer
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.resources.Resources
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.modules.SerializersModule
import java.time.Instant

private val JOINED = Instant.parse("2026-08-11T00:00:00Z")
private val TEAM = Team(TeamId(45), TeamName("Tree Gang"), null)
private val SEASON =
    TeamSeason(
        eventGroup = null,
        event =
            Event(
                id = 29.toEventId(),
                name = "Season 17 Financial".toEventName(),
                description = "".toEventDescription(),
                eventGroupId = null,
                riotTournamentId = 1.toRiotTournamentId(),
                createdAt = JOINED,
                startDate = JOINED,
                endDate = JOINED,
                status = EventStatus.ACTIVE,
                eventStages = setOf(EventStage.REGULAR_SEASON),
            ),
        team = TEAM,
        roster =
            listOf(
                RosterMember(
                    PlayerId(7),
                    PlayerName("ruuffian"),
                    JOINED,
                    captainStints = listOf(CaptainStint(JOINED, null)),
                ),
            ),
        series =
            listOf(
                PlayedSeries(
                    Series(
                        id = SeriesId(42),
                        eventId = 29.toEventId(),
                        eventStage = EventStage.REGULAR_SEASON,
                        totalGames = 1,
                        participants = TEAM.id to TeamId(46),
                        result = SeriesResult(TEAM.id, TeamId(46)),
                        status = SeriesStatus.COMPLETE,
                    ),
                    listOf(
                        PlayedGame(
                            Game(GameId(88), SeriesId(42), null, null, 1, JOINED, GameResult(TEAM.id, TeamId(46))),
                            players = null,
                        ),
                    ),
                ),
            ),
    )

private fun ApplicationTestBuilder.serve(service: IHistoryService) {
    install(Resources)
    install(ContentNegotiation) {
        json(Json { serializersModule = SerializersModule { contextual(Instant::class, InstantSerializer) } })
    }
    application {
        setupStatusPages()
        authenticatedRouting(ADMIN_PRINCIPAL) {
            teamRoutesV1(mockk(), service)
            playerRoutesV1(mockk(), service)
        }
    }
}

class HistoryRouteTest :
    StringSpec({
        "a player's history serializes the stint, roster, series and games" {
            val service = mockk<IHistoryService>()
            every { service.getPlayerHistory(PlayerId(7)) } returns listOf(HistoryEntry(SEASON, JOINED))
            testApplication {
                serve(service)
                val response = client.get("/player/7/history")
                response.status shouldBe HttpStatusCode.OK
                val entry =
                    Json
                        .parseToJsonElement(response.bodyAsText())
                        .jsonArray
                        .single()
                        .jsonObject
                entry["joinedAt"].toString() shouldBe "\"2026-08-11T00:00:00Z\""
                entry["leftAt"].toString() shouldBe "null"
                entry["roster"].toString() shouldBe
                    """[{"id":7,"name":"ruuffian","joinedAt":"2026-08-11T00:00:00Z","leftAt":null,""" +
                    """"captainStints":[{"startedAt":"2026-08-11T00:00:00Z","endedAt":null}]}]"""
                val series = entry["series"]!!.jsonArray.single().jsonObject
                series["winnerTeamId"].toString() shouldBe "45"
                series["games"]!!.jsonArray.size shouldBe 1
            }
        }

        "a team's history is served, and an unknown team is a 404" {
            val service = mockk<IHistoryService>()
            every { service.getTeamHistory(TEAM.id) } returns listOf(HistoryEntry(SEASON))
            every { service.getTeamHistory(TeamId(9)) } throws NoSuchElementException("Team not found")
            testApplication {
                serve(service)
                client.get("/team/45/history").status shouldBe HttpStatusCode.OK
                client.get("/team/9/history").status shouldBe HttpStatusCode.NotFound
            }
        }
    })
