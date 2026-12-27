package services

import com.lowbudgetlcs.domain.event.models.Event
import com.lowbudgetlcs.domain.event.models.toEventDescription
import com.lowbudgetlcs.domain.event.models.toEventId
import com.lowbudgetlcs.domain.event.models.toEventName
import com.lowbudgetlcs.domain.event.models.toRiotTournamentId
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.event.models.types.EventStatus
import com.lowbudgetlcs.domain.series.SeriesService
import com.lowbudgetlcs.domain.series.game.models.Game
import com.lowbudgetlcs.domain.series.game.models.GameResult
import com.lowbudgetlcs.domain.series.game.models.types.GameId
import com.lowbudgetlcs.domain.series.models.NewSeries
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.series.models.SeriesQuery
import com.lowbudgetlcs.domain.series.models.SeriesResult
import com.lowbudgetlcs.domain.series.models.filterByStatus
import com.lowbudgetlcs.domain.series.models.toSeriesId
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.toTeamId
import com.lowbudgetlcs.domain.team.models.toTeamName
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.gateways.riot.tournament.IRiotTournamentGateway
import com.lowbudgetlcs.repositories.event.IEventRepository
import com.lowbudgetlcs.repositories.game.IGameRepository
import com.lowbudgetlcs.repositories.series.ISeriesRepository
import com.lowbudgetlcs.repositories.team.ITeamRepository
import com.lowbudgetlcs.repositories.tournamentcode.ITournamentCodeRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant

class SeriesServiceTest :
    StringSpec({
        val codeRepo = mockk<ITournamentCodeRepository>(relaxed = false)
        val eventRepo = mockk<IEventRepository>(relaxed = false)
        val teamRepo = mockk<ITeamRepository>(relaxed = false)
        val seriesRepo = mockk<ISeriesRepository>(relaxed = false)
        val gameGateway = mockk<IRiotTournamentGateway>(relaxed = false)
        val gameRepo = mockk<IGameRepository>(relaxed = false)
        val service = SeriesService(codeRepo, seriesRepo, eventRepo, teamRepo, gameRepo, gameGateway)

        beforeTest { clearMocks(codeRepo, eventRepo, teamRepo, seriesRepo, gameGateway, gameRepo) }

        val event =
            Event(
                id = 0.toEventId(),
                name = "Test".toEventName(),
                description = "Testing 2".toEventDescription(),
                riotTournamentId = 0.toRiotTournamentId(),
                createdAt = Instant.now(),
                startDate = Instant.now(),
                endDate = Instant.now().plusSeconds(6L),
                status = EventStatus.ACTIVE,
                eventGroupId = null,
                eventStages = setOf(EventStage.REGULAR_SEASON),
            )
        val team1 =
            Team(
                id = 1.toTeamId(),
                name = "testing".toTeamName(),
                logo = "abcd",
            )
        val team2 =
            Team(
                id = 2.toTeamId(),
                name = "testing2".toTeamName(),
                logo = "abcddsa",
            )
        val participatingTeams =
            Pair(
                team1.id,
                team2.id,
            )
        val expectedSeries =
            Series(
                id = 1.toSeriesId(),
                totalGames = 3,
                eventId = event.id,
                participants = participatingTeams,
                result = null,
                eventStage = EventStage.REGULAR_SEASON,
                status = SeriesStatus.NOT_STARTED,
            )

        val newSeries =
            NewSeries(
                eventId = event.id,
                participantIds = participatingTeams,
                totalGames = 3,
                eventStage = EventStage.REGULAR_SEASON,
            )
        "createSeries succeeds for valid input" {
            every { seriesRepo.insert(newSeries) } returns expectedSeries
            every { teamRepo.getById(participatingTeams.first) } returns team1
            every { teamRepo.getById(participatingTeams.second) } returns team2
            every { teamRepo.isInEvent(any(), event.id) } returns true

            service.createSeries(newSeries) shouldBe expectedSeries

            verify(exactly = 1) { seriesRepo.insert(newSeries) }
        }

        "createSeries fails if a team is not in the event" {
            every { teamRepo.getById(participatingTeams.first) } returns team1
            every { teamRepo.getById(participatingTeams.second) } returns team2
            every { teamRepo.isInEvent(team1.id, event.id) } returns true
            every { teamRepo.isInEvent(team2.id, event.id) } returns false

            shouldThrow<IllegalStateException> { service.createSeries(newSeries) }
            verify(exactly = 0) { seriesRepo.insert(any()) }
        }

        "createSeries fails for 0 games to win" {
            shouldThrow<IllegalArgumentException> {
                service.createSeries(
                    newSeries.copy(totalGames = 0),
                )
            }
            // repo.insert should never be called
            verify(exactly = 0) { seriesRepo.insert(any()) }
        }

        "createSeries fails for a team against itself" {
            shouldThrow<IllegalArgumentException> {
                service.createSeries(newSeries.copy(participantIds = team1.id to team1.id))
            }
            verify(exactly = 0) { seriesRepo.insert(any()) }
        }

        "getAllTeams returns repo data" {
            val series =
                listOf(
                    Series(
                        id = SeriesId(1),
                        eventId = EventId(1),
                        totalGames = 3,
                        participants = participatingTeams,
                        result = null,
                        eventStage = EventStage.REGULAR_SEASON,
                        status = SeriesStatus.NOT_STARTED,
                    ),
                    Series(
                        id = SeriesId(2),
                        eventId = EventId(1),
                        totalGames = 3,
                        participants = participatingTeams,
                        result = null,
                        eventStage = EventStage.REGULAR_SEASON,
                        status = SeriesStatus.NOT_STARTED,
                    ),
                )

            every { seriesRepo.getAllByEventId(EventId(1)) } returns series

            val result = service.getAllSeriesFromEvent(EventId(1))
            result.map { it.id } shouldContainExactly listOf(SeriesId(1), SeriesId(2))

            verify(exactly = 1) { seriesRepo.getAllByEventId(EventId(1)) }
        }

        "getSeries throws for unknown id" {
            val id = SeriesId(999)
            every { seriesRepo.getById(id) } returns null

            val ex = shouldThrow<NoSuchElementException> { service.getSeries(id) }
            ex.message shouldBe "Series not found"

            verify(exactly = 1) { seriesRepo.getById(id) }
        }

        val openSeries =
            Series(
                id = SeriesId(1),
                eventId = EventId(1),
                totalGames = 3,
                participants = participatingTeams,
                result = null,
                eventStage = EventStage.PLAYOFFS,
                status = SeriesStatus.NOT_STARTED,
            )
        val closedSeries =
            openSeries.copy(
                id = SeriesId(2),
                status = SeriesStatus.COMPLETE,
            )
        val bothSeries = listOf(openSeries, closedSeries)

        "filterByStatus returns only not-started series for status = NOT_STARTED" {
            bothSeries.filterByStatus(
                SeriesQuery(teamIds = null, eventStage = null, status = SeriesStatus.NOT_STARTED),
            ) shouldContainExactly listOf(openSeries)
        }

        "filterByStatus returns only complete series for status = COMPLETE" {
            bothSeries.filterByStatus(
                SeriesQuery(teamIds = null, eventStage = null, status = SeriesStatus.COMPLETE),
            ) shouldContainExactly listOf(closedSeries)
        }

        "filterByStatus is unfiltered when status is omitted" {
            bothSeries.filterByStatus(
                SeriesQuery(teamIds = null, eventStage = null),
            ) shouldContainExactly bothSeries

            bothSeries.filterByStatus(null) shouldContainExactly bothSeries
        }

        "filterByStatus distinguishes two series with identical participants and stage" {
            openSeries.participants shouldBe closedSeries.participants
            openSeries.eventStage shouldBe closedSeries.eventStage

            bothSeries.filterByStatus(
                SeriesQuery(teamIds = null, eventStage = null, status = SeriesStatus.NOT_STARTED),
            ) shouldContainExactly listOf(openSeries)
        }

        fun seriesOf(
            totalGames: Int,
            status: SeriesStatus = SeriesStatus.IN_PROGRESS,
        ) = Series(
            id = SeriesId(50),
            eventId = EventId(1),
            totalGames = totalGames,
            participants = participatingTeams,
            result = null,
            eventStage = EventStage.PLAYOFFS,
            status = status,
        )

        fun gamesWon(winners: List<TeamId>) =
            winners.mapIndexed { i, winner ->
                Game(
                    id = GameId(i + 1),
                    seriesId = SeriesId(50),
                    tournamentCodeId = null,
                    riotMatchId = null,
                    number = i + 1,
                    createdAt = Instant.parse("2026-07-14T23:12:04Z"),
                    result = GameResult(winner, if (winner == team1.id) team2.id else team1.id),
                )
            }

        fun arrange(
            series: Series,
            winners: List<TeamId> = emptyList(),
        ) {
            every { seriesRepo.getById(any()) } returns series
            every { seriesRepo.markInProgress(any()) } returns Unit
            every { gameRepo.getBySeriesId(any()) } returns gamesWon(winners)
            every { seriesRepo.setStatus(series.id, any(), any(), any()) } returns
                series.copy(status = SeriesStatus.COMPLETE)
        }

        "Bo3 closes at 2-0" {
            val series = seriesOf(3)
            arrange(series, listOf(team1.id, team1.id))

            service.evaluateCompletion(series.id)

            verify(exactly = 1) {
                seriesRepo.setStatus(series.id, SeriesStatus.COMPLETE, SeriesResult(team1.id, team2.id), false)
            }
        }

        "Bo3 closes at 2-1" {
            val series = seriesOf(3)
            arrange(series, listOf(team1.id, team2.id, team1.id))

            service.evaluateCompletion(series.id)

            verify(exactly = 1) {
                seriesRepo.setStatus(series.id, SeriesStatus.COMPLETE, SeriesResult(team1.id, team2.id), false)
            }
        }

        "Bo3 does not close at 1-1" {
            val series = seriesOf(3)
            arrange(series, listOf(team1.id, team2.id))

            service.evaluateCompletion(series.id)

            verify(exactly = 0) { seriesRepo.setStatus(any(), any(), any(), any()) }
        }

        "the first game on a not-started series starts it" {
            val series = seriesOf(3, status = SeriesStatus.NOT_STARTED)
            arrange(series, listOf(team1.id))

            service.evaluateCompletion(series.id).status shouldBe SeriesStatus.IN_PROGRESS

            verify(exactly = 1) { seriesRepo.markInProgress(series.id) }
        }

        "Bo5 closes at 3-0, 3-1 and 3-2 but not 2-2" {
            listOf(
                listOf(team1.id, team1.id, team1.id),
                listOf(team1.id, team2.id, team1.id, team1.id),
                listOf(team1.id, team2.id, team1.id, team2.id, team1.id),
            ).forEach { winners ->
                clearMocks(codeRepo, eventRepo, teamRepo, seriesRepo, gameGateway, gameRepo)
                val series = seriesOf(5)
                arrange(series, winners)

                service.evaluateCompletion(series.id)

                verify(exactly = 1) {
                    seriesRepo.setStatus(series.id, SeriesStatus.COMPLETE, SeriesResult(team1.id, team2.id), false)
                }
            }

            clearMocks(codeRepo, eventRepo, teamRepo, seriesRepo, gameGateway, gameRepo)
            val drawn = seriesOf(5)
            arrange(drawn, listOf(team1.id, team2.id, team1.id, team2.id))

            service.evaluateCompletion(drawn.id)

            verify(exactly = 0) { seriesRepo.setStatus(any(), any(), any(), any()) }
        }

        "the winner recorded is the team with more wins" {
            val series = seriesOf(3)
            arrange(series, listOf(team2.id, team1.id, team2.id))

            service.evaluateCompletion(series.id)

            verify(exactly = 1) {
                seriesRepo.setStatus(series.id, SeriesStatus.COMPLETE, SeriesResult(team2.id, team1.id), false)
            }
        }

        "a cancelled series does not close when another result arrives" {
            val series = seriesOf(3, SeriesStatus.CANCELLED)
            arrange(series, listOf(team1.id, team1.id, team1.id))

            service.evaluateCompletion(series.id)

            verify(exactly = 0) { seriesRepo.setStatus(any(), any(), any(), any()) }
            verify(exactly = 0) { gameRepo.getBySeriesId(any()) }
        }

        "an already-completed series is not re-evaluated or double-written" {
            val series = seriesOf(3, SeriesStatus.COMPLETE)
            arrange(series, listOf(team1.id, team1.id))

            service.evaluateCompletion(series.id)

            verify(exactly = 0) { seriesRepo.setStatus(any(), any(), any(), any()) }
            verify(exactly = 0) { gameRepo.getBySeriesId(any()) }
        }

        "a series with no recorded results stays open" {
            val series = seriesOf(3)
            arrange(series)

            service.evaluateCompletion(series.id)

            verify(exactly = 0) { seriesRepo.setStatus(any(), any(), any(), any()) }
        }
    })
