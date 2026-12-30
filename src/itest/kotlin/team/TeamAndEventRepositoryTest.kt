package team

import com.lowbudgetlcs.domain.event.models.Event
import com.lowbudgetlcs.domain.event.models.NewEvent
import com.lowbudgetlcs.domain.event.models.toEventDescription
import com.lowbudgetlcs.domain.event.models.toEventName
import com.lowbudgetlcs.domain.event.models.toRiotTournamentId
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.event.models.types.EventStatus
import com.lowbudgetlcs.domain.player.models.NewPlayer
import com.lowbudgetlcs.domain.player.models.Player
import com.lowbudgetlcs.domain.player.models.toPlayerName
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.toTeamName
import com.lowbudgetlcs.repositories.event.EventRepository
import com.lowbudgetlcs.repositories.player.PlayerRepository
import com.lowbudgetlcs.repositories.team.TeamRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.StringSpec
import io.kotest.extensions.testcontainers.JdbcDatabaseContainerSpecExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.jooq.SQLDialect
import org.jooq.exception.DataAccessException
import org.jooq.impl.DSL
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile
import java.time.Instant
import java.time.temporal.ChronoUnit

class TeamAndEventRepositoryTest :
    StringSpec({
        val postgres =
            PostgreSQLContainer("postgres:15-alpine").apply {
                withCopyFileToContainer(MountableFile.forClasspathResource("sql"), "/docker-entrypoint-initdb.d/")
            }
        val ds = install(JdbcDatabaseContainerSpecExtension(postgres))
        val dslContext = DSL.using(ds, SQLDialect.POSTGRES)
        val eventRepo = EventRepository(dslContext)
        val teamRepo = TeamRepository(dslContext)
        val playerRepo = PlayerRepository(dslContext)
        val now = Instant.now().truncatedTo(ChronoUnit.MICROS)
        lateinit var season1: Event
        lateinit var season2: Event
        lateinit var team: Team
        lateinit var player: Player

        fun insertEvent(name: String) =
            eventRepo.insert(
                NewEvent(
                    name = name.toEventName(),
                    description = "".toEventDescription(),
                    startDate = now,
                    endDate = now.plusSeconds(604_800L),
                    status = EventStatus.ACTIVE,
                    eventStages = setOf(EventStage.REGULAR_SEASON),
                ),
                12345.toRiotTournamentId(),
            )!!

        beforeSpec {
            season1 = insertEvent("Season 1")
            season2 = insertEvent("Season 2")
            team = teamRepo.insert(NewTeam("Test Team".toTeamName()))!!
            player = playerRepo.insert(NewPlayer("ruuffian".toPlayerName()))!!
        }

        "a team is created with its logo and event, or with neither" {
            val entered = teamRepo.insert(NewTeam("Entered".toTeamName(), "logo.png", season1.id))!!
            entered.logo shouldBe "logo.png"
            teamRepo.isInEvent(entered.id, season1.id) shouldBe true
            teamRepo.removeFromEvent(entered.id, season1.id)

            val plain = teamRepo.insert(NewTeam("Plain".toTeamName()))!!
            plain.logo shouldBe null
            teamRepo.isInEvent(plain.id, season1.id) shouldBe false
        }

        "a team stays in its old event when it enters a new one, and entering twice changes nothing" {
            teamRepo.addToEvent(team.id, season1.id)
            teamRepo.addToEvent(team.id, season2.id)
            teamRepo.addToEvent(team.id, season2.id)

            teamRepo.getByEventId(season1.id) shouldBe listOf(team)
            teamRepo.getByEventId(season2.id) shouldBe listOf(team)
            teamRepo.isInEvent(team.id, season1.id) shouldBe true
        }

        "each event has its own roster" {
            teamRepo.insertPlayerTeamLink(team.id, season1.id, player.id) {}
            playerRepo.getRoster(team.id, season1.id) shouldBe listOf(player)
            playerRepo.getRoster(team.id, season2.id).shouldBeEmpty()

            teamRepo.insertPlayerTeamLink(team.id, season2.id, player.id) {}
            teamRepo.getByPlayerId(player.id) shouldBe listOf(team)

            teamRepo.endPlayerTeamLink(team.id, season2.id, player.id) {} shouldBe true
            teamRepo.endPlayerTeamLink(team.id, season2.id, player.id) {} shouldBe false
            playerRepo.getRoster(team.id, season1.id) shouldBe listOf(player)
        }

        "a player cannot join the roster of a team that is not in the event" {
            val outsiders = teamRepo.insert(NewTeam("Outsiders".toTeamName()))!!
            shouldThrow<DataAccessException> {
                teamRepo.insertPlayerTeamLink(outsiders.id, season1.id, player.id) {}
            }
        }

        "leaving an event leaves the other events alone" {
            teamRepo.removeFromEvent(team.id, season2.id) shouldBe true
            teamRepo.removeFromEvent(team.id, season2.id) shouldBe false
            teamRepo.isInEvent(team.id, season1.id) shouldBe true
        }

        "team names are unique, ignoring case" {
            teamRepo.getByName("TEST team".toTeamName()) shouldBe team
            shouldThrow<DataAccessException> { teamRepo.insert(NewTeam("test TEAM".toTeamName())) }
        }
    })
