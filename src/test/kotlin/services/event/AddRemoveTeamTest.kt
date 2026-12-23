package services.events

import com.lowbudgetlcs.domain.ConflictException
import com.lowbudgetlcs.domain.event.EventService
import com.lowbudgetlcs.domain.event.models.NewEvent
import com.lowbudgetlcs.domain.event.models.toEvent
import com.lowbudgetlcs.domain.event.models.toEventDescription
import com.lowbudgetlcs.domain.event.models.toEventId
import com.lowbudgetlcs.domain.event.models.toEventName
import com.lowbudgetlcs.domain.event.models.toEventWithTeams
import com.lowbudgetlcs.domain.event.models.toRiotTournamentId
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.event.models.types.EventStatus
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.toTeam
import com.lowbudgetlcs.domain.team.models.toTeamId
import com.lowbudgetlcs.domain.team.models.toTeamName
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.gateways.riot.tournament.IRiotTournamentGateway
import com.lowbudgetlcs.repositories.event.IEventRepository
import com.lowbudgetlcs.repositories.series.ISeriesRepository
import com.lowbudgetlcs.repositories.team.ITeamRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import java.time.Instant
import java.time.temporal.ChronoUnit

class AddRemoveTeamTest :
    FunSpec({
        val eventRepo = mockk<IEventRepository>()
        val tournamentGate = mockk<IRiotTournamentGateway>()
        val teamRepo = mockk<ITeamRepository>()
        val seriesRepo = mockk<ISeriesRepository>()
        val service = EventService(eventRepo, tournamentGate, teamRepo, seriesRepo)
        val start = Instant.now()
        val end = Instant.now().plusSeconds(3600L)
        val newEvent =
            NewEvent(
                name = "Test".toEventName(),
                description = "This is a test.".toEventDescription(),
                startDate = start,
                endDate = end,
                status = EventStatus.ACTIVE,
                eventStages = setOf(EventStage.REGULAR_SEASON),
            )
        val expectedEvent =
            newEvent.toEvent(
                id = 0.toEventId(),
                createdAt = Instant.now().truncatedTo(ChronoUnit.MILLIS),
                riotTournamentId = 9999.toRiotTournamentId(),
            )
        val newTeam =
            NewTeam(
                name = "TEST".toTeamName(),
            )
        val expectedTeam = newTeam.toTeam(0.toTeamId())
        val expectedEventWithTeams = expectedEvent.toEventWithTeams(listOf(expectedTeam))

        test("addTeam() enters a team into an event") {
            every { eventRepo.getById(expectedEvent.id) } returns expectedEvent
            every { teamRepo.getById(expectedTeam.id) } returns expectedTeam
            every { teamRepo.addToEvent(expectedTeam.id, expectedEvent.id) } just runs
            every { teamRepo.getByEventId(expectedEvent.id) } returns listOf(expectedTeam)

            service.addTeam(expectedEvent.id, expectedTeam.id) shouldBe expectedEventWithTeams
            verify(exactly = 1) { teamRepo.addToEvent(expectedTeam.id, expectedEvent.id) }
        }

        test("removeTeam() takes a team out of an event") {
            every { eventRepo.getById(expectedEvent.id) } returns expectedEvent
            every { teamRepo.getById(expectedTeam.id) } returns expectedTeam
            every { seriesRepo.getAllByEventId(expectedEvent.id) } returns emptyList()
            every { teamRepo.removeFromEvent(expectedTeam.id, expectedEvent.id) } returns true
            every { teamRepo.getByEventId(expectedEvent.id) } returns emptyList()

            service.removeTeam(expectedEvent.id, expectedTeam.id).teams shouldBe emptyList()
        }

        test("removeTeam() throws if the team is not in the event") {
            every { eventRepo.getById(expectedEvent.id) } returns expectedEvent
            every { teamRepo.getById(expectedTeam.id) } returns expectedTeam
            every { seriesRepo.getAllByEventId(expectedEvent.id) } returns emptyList()
            every { teamRepo.removeFromEvent(expectedTeam.id, expectedEvent.id) } returns false

            shouldThrow<NoSuchElementException> { service.removeTeam(expectedEvent.id, expectedTeam.id) }
        }

        test("removeTeam() refuses a team that has series in the event") {
            val series =
                Series(
                    id = SeriesId(1),
                    eventId = expectedEvent.id,
                    eventStage = EventStage.REGULAR_SEASON,
                    totalGames = 3,
                    participants = TeamId(99) to expectedTeam.id,
                    result = null,
                    status = SeriesStatus.NOT_STARTED,
                )
            val teams = mockk<ITeamRepository>()
            every { eventRepo.getById(expectedEvent.id) } returns expectedEvent
            every { teams.getById(expectedTeam.id) } returns expectedTeam
            every { seriesRepo.getAllByEventId(expectedEvent.id) } returns listOf(series)

            shouldThrow<ConflictException> {
                EventService(eventRepo, tournamentGate, teams, seriesRepo).removeTeam(expectedEvent.id, expectedTeam.id)
            }.reason shouldBe "TEAM_HAS_SERIES"
            verify(exactly = 0) { teams.removeFromEvent(any(), any()) }
        }
    })
