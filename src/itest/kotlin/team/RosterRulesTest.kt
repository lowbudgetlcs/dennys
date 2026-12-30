package team

import com.lowbudgetlcs.domain.ConflictException
import com.lowbudgetlcs.domain.account.models.NewAccount
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.event.models.NewEvent
import com.lowbudgetlcs.domain.event.models.toEventDescription
import com.lowbudgetlcs.domain.event.models.toEventName
import com.lowbudgetlcs.domain.event.models.toRiotTournamentId
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.event.models.types.EventStatus
import com.lowbudgetlcs.domain.eventgroup.models.NewEventGroup
import com.lowbudgetlcs.domain.eventgroup.models.toEventGroupName
import com.lowbudgetlcs.domain.eventgroup.models.types.EventGroupId
import com.lowbudgetlcs.domain.player.models.NewPlayer
import com.lowbudgetlcs.domain.player.models.toPlayerName
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.team.TeamService
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.toTeamName
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.repositories.account.AccountRepository
import com.lowbudgetlcs.repositories.event.EventRepository
import com.lowbudgetlcs.repositories.eventgroup.EventGroupRepository
import com.lowbudgetlcs.repositories.player.PlayerRepository
import com.lowbudgetlcs.repositories.team.TeamRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.StringSpec
import io.kotest.extensions.testcontainers.JdbcDatabaseContainerSpecExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.jooq.storage.tables.references.CAPTAIN_STINTS
import org.jooq.storage.tables.references.PLAYERS_TO_TEAM
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile
import java.time.Instant

private const val PUUID = "mCLCPW2XhEy2NpOk3yoDHWPN-Fu-tWnZ-klQ1lBMNgH38k-0JTN27aBh0xT9_F2aD4SvkLj1CpC791"

class RosterRulesTest :
    StringSpec({
        val postgres =
            PostgreSQLContainer("postgres:15-alpine").apply {
                withCopyFileToContainer(MountableFile.forClasspathResource("sql"), "/docker-entrypoint-initdb.d/")
            }
        val ds = install(JdbcDatabaseContainerSpecExtension(postgres))
        val dsl = DSL.using(ds, SQLDialect.POSTGRES)
        val events = EventRepository(dsl)
        val teams = TeamRepository(dsl)
        val players = PlayerRepository(dsl)
        val service = TeamService(teams, players, AccountRepository(dsl), events)
        var division = EventId(0)
        var otherDivision = EventId(0)
        var nextSeason = EventId(0)
        var a = TeamId(0)
        var b = TeamId(0)

        fun insertEvent(
            name: String,
            group: EventGroupId,
        ) = events
            .insert(
                NewEvent(
                    name = name.toEventName(),
                    description = "".toEventDescription(),
                    startDate = Instant.now(),
                    endDate = Instant.now().plusSeconds(3_600L),
                    status = EventStatus.ACTIVE,
                    eventStages = setOf(EventStage.REGULAR_SEASON),
                    eventGroupId = group,
                ),
                1.toRiotTournamentId(),
            )!!
            .id

        fun newPlayer(name: String): PlayerId = players.insert(NewPlayer(name.toPlayerName()))!!.id

        fun stints(playerId: PlayerId) =
            dsl
                .selectFrom(PLAYERS_TO_TEAM)
                .where(PLAYERS_TO_TEAM.PLAYER_ID.eq(playerId.value))
                .orderBy(PLAYERS_TO_TEAM.ID)
                .fetch { it.teamId to (it.leftAt != null) }

        /** A team entered in both divisions, with every player on both rosters. */
        fun newRoster(
            name: String,
            roster: List<PlayerId>,
        ): TeamId {
            val team = teams.insert(NewTeam(name.toTeamName()))!!.id
            listOf(division, otherDivision).forEach { event ->
                teams.addToEvent(team, event)
                roster.forEach { service.addPlayerToTeam(it, team, event) }
            }
            return team
        }

        fun captaincies(
            team: TeamId,
            event: EventId,
        ) = dsl
            .selectFrom(CAPTAIN_STINTS)
            .where(CAPTAIN_STINTS.TEAM_ID.eq(team.value))
            .and(CAPTAIN_STINTS.EVENT_ID.eq(event.value))
            .orderBy(CAPTAIN_STINTS.ID)
            .fetch()

        beforeSpec {
            val groups = EventGroupRepository(dsl)
            val season = groups.insert(NewEventGroup("Season 17".toEventGroupName()))!!.id
            division = insertEvent("Economy", season)
            otherDivision = insertEvent("Commercial", season)
            nextSeason = insertEvent("Next", groups.insert(NewEventGroup("Season 18".toEventGroupName()))!!.id)
            a = teams.insert(NewTeam("Team A".toTeamName()))!!.id
            b = teams.insert(NewTeam("Team B".toTeamName()))!!.id
            listOf(division, otherDivision, nextSeason).forEach {
                teams.addToEvent(a, it)
                teams.addToEvent(b, it)
            }
        }

        "leaving A for B keeps both stints, and the way back is closed until next season" {
            val player = newPlayer("mover")
            service.addPlayerToTeam(player, a, division)
            service.removePlayerFromTeam(player, a, division).players.shouldBeEmpty()
            service.addPlayerToTeam(player, b, division)
            stints(player) shouldContainExactly listOf(a.value to true, b.value to false)
            teams.getByPlayerId(player).map { it.id } shouldContainExactly listOf(b)

            service.removePlayerFromTeam(player, b, division)
            shouldThrow<ConflictException> { service.addPlayerToTeam(player, a, division) }.reason shouldBe
                "RETURNING_PLAYER"
            service.addPlayerToTeam(player, a, nextSeason).players.map { it.id } shouldContainExactly listOf(player)
        }

        "an active roster in another division blocks, one in another season doesn't" {
            val player = newPlayer("divided")
            service.addPlayerToTeam(player, a, division)
            shouldThrow<ConflictException> { service.addPlayerToTeam(player, b, otherDivision) }.reason shouldBe
                "ALREADY_ROSTERED"
            service.addPlayerToTeam(player, b, nextSeason)
        }

        "of simultaneous adds to different teams, one wins" {
            val player = newPlayer("wanted")
            val outcomes =
                coroutineScope {
                    listOf(a, b, a, b)
                        .map {
                            async(Dispatchers.IO) {
                                runCatching { service.addPlayerToTeam(player, it, division) }.isSuccess
                            }
                        }.awaitAll()
                }
            outcomes.count { it } shouldBe 1
            stints(player).size shouldBe 1
        }

        "a Riot account resolves to its player's teams in that event only, even after leaving" {
            val player = newPlayer("winner")
            val accounts = AccountRepository(dsl)
            val account = accounts.insert(NewAccount("winner", "NA1"), Puuid(PUUID))!!
            accounts.updatePlayerId(account.id, player)
            service.addPlayerToTeam(player, a, division)
            service.removePlayerFromTeam(player, a, division)
            service.addPlayerToTeam(player, a, division)
            service.addPlayerToTeam(player, b, nextSeason)

            teams.getTeamIdsByPuuids(listOf(Puuid(PUUID)), division) shouldContainExactly listOf(a)
            service.removePlayerFromTeam(player, a, division)
            teams.getTeamIdsByPuuids(listOf(Puuid(PUUID)), division) shouldContainExactly listOf(a)
            teams.getTeamIdsByPuuids(listOf(Puuid(PUUID)), nextSeason) shouldContainExactly listOf(b)
        }

        "a captain is transferred, not removed, and past captaincies are kept" {
            val (first, second) = listOf("first", "second").map(::newPlayer)
            val team = newRoster("Transfers", listOf(first, second))
            service.getTeamWithPlayers(team, division).captainId shouldBe null
            service.setCaptain(first, team, division).captainId shouldBe first
            service.setCaptain(first, team, division)
            captaincies(team, division).size shouldBe 1

            shouldThrow<ConflictException> { service.removePlayerFromTeam(first, team, division) }.reason shouldBe
                "CAPTAIN_REQUIRES_REPLACEMENT"
            service.setCaptain(second, team, division).captainId shouldBe second
            service.removePlayerFromTeam(first, team, division).players.map { it.id } shouldContainExactly
                listOf(second)
            captaincies(team, division).map { it.playerId to (it.endedAt == null) } shouldContainExactly
                listOf(first.value to false, second.value to true)
        }

        "only a player on the active roster can be captain" {
            val (captain, former) = listOf("current", "former").map(::newPlayer)
            val team = newRoster("Actives", listOf(captain, former))
            service.setCaptain(captain, team, division)
            service.removePlayerFromTeam(former, team, division)

            shouldThrow<NoSuchElementException> { service.setCaptain(former, team, division) }
            shouldThrow<NoSuchElementException> { service.setCaptain(newPlayer("outsider"), team, division) }
            teams.getCaptainId(team, division) shouldBe captain
        }

        "each event has its own captain" {
            val (first, second) = listOf("regular", "playoffs").map(::newPlayer)
            val team = newRoster("Split", listOf(first, second))
            service.setCaptain(first, team, division)
            service.setCaptain(second, team, otherDivision)
            teams.getCaptainId(team, division) shouldBe first

            service.setCaptain(second, team, division)
            service.setCaptain(first, team, otherDivision)
            teams.getCaptainId(team, division) shouldBe second
            service.removePlayerFromTeam(first, team, division)
            teams.getCaptainId(team, otherDivision) shouldBe first
        }

        "simultaneous transfers leave one captain and stints that follow each other" {
            val roster = (1..4).map { newPlayer("racer $it") }
            val team = newRoster("Racers", roster)
            coroutineScope {
                List(5) { roster }
                    .flatten()
                    .map { async(Dispatchers.IO) { service.setCaptain(it, team, division) } }
                    .awaitAll()
            }
            val stints = captaincies(team, division)
            stints.count { it.endedAt == null } shouldBe 1
            stints.zipWithNext().all { (earlier, later) ->
                earlier.startedAt!! <= earlier.endedAt!! && earlier.endedAt!! <= later.startedAt!!
            } shouldBe true
        }

        "a transfer racing a removal never leaves a captain off the roster" {
            repeat(20) { round ->
                val (captain, heir) = listOf("captain $round", "heir $round").map(::newPlayer)
                val team = newRoster("Round $round", listOf(captain, heir))
                service.setCaptain(captain, team, division)
                coroutineScope {
                    listOf(
                        async(Dispatchers.IO) { runCatching { service.setCaptain(heir, team, division) } },
                        async(Dispatchers.IO) { runCatching { service.removePlayerFromTeam(heir, team, division) } },
                    ).awaitAll()
                }
                val current = service.getTeamWithPlayers(team, division)
                current.players.count { it.id == current.captainId } shouldBe 1
            }
        }
    })
