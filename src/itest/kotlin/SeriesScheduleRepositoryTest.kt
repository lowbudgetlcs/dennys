import com.lowbudgetlcs.domain.event.models.Event
import com.lowbudgetlcs.domain.event.models.NewEvent
import com.lowbudgetlcs.domain.event.models.toEventDescription
import com.lowbudgetlcs.domain.event.models.toEventName
import com.lowbudgetlcs.domain.event.models.toRiotTournamentId
import com.lowbudgetlcs.domain.event.models.toShortcode
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.event.models.types.EventStatus
import com.lowbudgetlcs.domain.eventgroup.models.NewEventGroup
import com.lowbudgetlcs.domain.eventgroup.models.toEventGroupName
import com.lowbudgetlcs.domain.eventgroup.models.types.EventGroupId
import com.lowbudgetlcs.domain.series.game.models.GameResult
import com.lowbudgetlcs.domain.series.game.models.NewGame
import com.lowbudgetlcs.domain.series.game.models.NewTournamentCode
import com.lowbudgetlcs.domain.series.models.NewSeries
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.series.models.SeriesScheduleQuery
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.toTeamName
import com.lowbudgetlcs.repositories.event.EventRepository
import com.lowbudgetlcs.repositories.eventgroup.EventGroupRepository
import com.lowbudgetlcs.repositories.game.GameRepository
import com.lowbudgetlcs.repositories.series.SeriesRepository
import com.lowbudgetlcs.repositories.team.TeamRepository
import com.lowbudgetlcs.repositories.tournamentcode.TournamentCodeRepository
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.FunSpec
import io.kotest.extensions.testcontainers.JdbcDatabaseContainerSpecExtension
import io.kotest.matchers.shouldBe
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile
import java.time.Instant

class SeriesScheduleRepositoryTest :
    FunSpec({
        val postgres =
            PostgreSQLContainer("postgres:15-alpine").apply {
                withCopyFileToContainer(MountableFile.forClasspathResource("sql"), "/docker-entrypoint-initdb.d/")
            }
        val ds = install(JdbcDatabaseContainerSpecExtension(postgres)) { maximumPoolSize = 1 }
        val dsl = DSL.using(ds, SQLDialect.POSTGRES)
        val repo = SeriesRepository(dsl)

        // Week of Wednesday 2026-10-14 00:00 ET (04:00Z) to the next Wednesday.
        val weekStart = Instant.parse("2026-10-14T04:00:00Z")
        val weekEnd = Instant.parse("2026-10-21T04:00:00Z")

        var season = EventGroupId(0)
        var otherSeason = EventGroupId(0)
        lateinit var economy: Event
        lateinit var financial: Event
        lateinit var audit: Event
        lateinit var teams: List<Team>

        // Series in the season, by name. Economy: a-b at the week's start, a-c mid-week, b-c at the week's end (out).
        // Financial: c-d unscheduled. Audit: a-d before the week. Other season: a-b mid-week.
        lateinit var atStart: Series
        lateinit var midWeek: Series
        lateinit var atEnd: Series
        lateinit var unscheduled: Series
        lateinit var before: Series
        lateinit var elsewhere: Series

        beforeSpec {
            val groups = EventGroupRepository(dsl)
            season = groups.insert(NewEventGroup("Season".toEventGroupName()))!!.id
            otherSeason = groups.insert(NewEventGroup("Other season".toEventGroupName()))!!.id
            val events = EventRepository(dsl)
            var tournament = 0

            fun event(
                name: String,
                group: EventGroupId,
            ) = events.insert(
                NewEvent(
                    name = name.toEventName(),
                    description = "Schedule test.".toEventDescription(),
                    startDate = Instant.parse("2026-09-01T00:00:00Z"),
                    endDate = Instant.parse("2026-12-01T00:00:00Z"),
                    status = EventStatus.ACTIVE,
                    eventGroupId = group,
                    eventStages = setOf(EventStage.REGULAR_SEASON),
                ),
                riotTournamentId = (++tournament).toRiotTournamentId(),
            )!!
            economy = event("Economy", season)
            financial = event("Financial", season)
            audit = event("Audit", season)
            val otherEvent = event("Other", otherSeason)
            val teamRepo = TeamRepository(dsl)
            teams = listOf("A", "B", "C", "D").map { teamRepo.insert(NewTeam("Team $it".toTeamName()))!! }
            val (a, b, c, d) = teams

            fun series(
                event: Event,
                first: Team,
                second: Team,
                at: Instant?,
            ): Series {
                val s = repo.insert(NewSeries(event.id, EventStage.REGULAR_SEASON, 3, first.id to second.id))!!
                return at?.let { repo.setSchedule(s.id, it)!! } ?: s
            }
            atStart = series(economy, a, b, weekStart)
            midWeek = series(economy, a, c, Instant.parse("2026-10-16T23:00:00Z"))
            atEnd = series(economy, b, c, weekEnd)
            unscheduled = series(financial, c, d, null)
            before = series(audit, a, d, Instant.parse("2026-10-10T00:00:00Z"))
            elsewhere = series(otherEvent, a, b, Instant.parse("2026-10-15T00:00:00Z"))
        }

        fun ids(query: SeriesScheduleQuery) = repo.getByEventGroup(season, query).map { it.series.id }

        test("a week returns that week's series in the group, in time order; from is inclusive and to exclusive") {
            ids(SeriesScheduleQuery(from = weekStart, to = weekEnd)) shouldBe listOf(atStart.id, midWeek.id)
        }

        test("no filter returns every series in the group, unscheduled last") {
            ids(SeriesScheduleQuery()) shouldBe
                listOf(before.id, atStart.id, midWeek.id, atEnd.id, unscheduled.id)
        }

        test("scheduled=false returns only unscheduled series, and scheduled=true the rest") {
            ids(SeriesScheduleQuery(scheduled = false)) shouldBe listOf(unscheduled.id)
            ids(SeriesScheduleQuery(scheduled = true)) shouldBe listOf(before.id, atStart.id, midWeek.id, atEnd.id)
        }

        test("eventIds matches any of the events") {
            ids(SeriesScheduleQuery(eventIds = listOf(financial.id, audit.id))) shouldBe
                listOf(before.id, unscheduled.id)
        }

        test("anyTeamIds returns every series either team plays, and their match against each other once") {
            val (a, b) = teams
            ids(SeriesScheduleQuery(anyTeamIds = listOf(a.id, b.id))) shouldBe
                listOf(before.id, atStart.id, midWeek.id, atEnd.id)
        }

        test("status narrows the result") {
            repo.setStatus(atEnd.id, SeriesStatus.CANCELLED)
            ids(SeriesScheduleQuery(status = SeriesStatus.CANCELLED)) shouldBe listOf(atEnd.id)
            repo.setStatus(atEnd.id, SeriesStatus.NOT_STARTED)
        }

        test("a 2-1 series reports games won per team and its latest code and game times") {
            val (a, c) = teams[0] to teams[2]
            val codes = TournamentCodeRepository(dsl)
            val games = GameRepository(dsl)
            val results = listOf(c to a, a to c, a to c)
            val recorded =
                results.mapIndexed { i, (winner, loser) ->
                    val code = codes.insert(NewTournamentCode(midWeek.id, a.id, c.id), "SCHED-$i".toShortcode())!!
                    code to games.insert(NewGame(midWeek.id, code.id, null, GameResult(winner.id, loser.id)))!!
                }
            // A code issued after the last game, not played yet.
            val open = codes.insert(NewTournamentCode(midWeek.id, a.id, c.id), "SCHED-open".toShortcode())!!

            val summary = repo.getByEventGroup(season, SeriesScheduleQuery()).single { it.series.id == midWeek.id }

            summary.gamesWon shouldBe mapOf(a.id to 2, c.id to 1)
            summary.lastCodeIssuedAt shouldBe open.createdAt
            summary.lastGameAt shouldBe recorded.maxOf { it.second.createdAt }
            repo.getByEventGroup(season, SeriesScheduleQuery()).single { it.series.id == atStart.id }.gamesWon shouldBe
                emptyMap()
        }

        test("another group's series never appear") {
            ids(SeriesScheduleQuery()).contains(elsewhere.id) shouldBe false
            repo.getByEventGroup(otherSeason, SeriesScheduleQuery()).map { it.series.id } shouldBe listOf(elsewhere.id)
        }
    })
